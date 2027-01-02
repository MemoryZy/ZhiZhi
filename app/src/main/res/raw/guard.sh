#!/system/bin/sh
# 知止 后台回冻守护 v20
# 由 Shizuku 以 shell 身份拉起，独立于知止 App 进程
# v7：dumpsys 全部加超时，避免个别机型卡住整轮；最近任务只认 Task{ 行
# v8：支持熄屏到点全冻（读 soff 时间戳）
# v9：脚本自己轮询屏幕状态并计时
# v10：去掉 uid 缺失就不动手的限制，卡片消失即回冻；补心跳与判定日志，熄屏标记只在熄屏时生效
# v11：设备休眠期间跑不动时，亮屏后补做熄屏到点的那次全冻
# v12：进程已结束时不再被残留的最近任务卡片挡住回冻
# v13：发现熄屏时把知止的前台服务叫起来，交给精确闹钟兜底
# v14：前台判断提到进程判断之前，冻结前再确认一次，避免刚点开的应用被冻回去
# v15：新增「必须冻结」清单，隐藏应用即使任务丢了也会被补冻；没任务时守护也不再退出；修正卡片判定
# v16：卡片判定排除「不进最近任务」的任务，这类任务会以 isExcluded 长期留在转储里，不能当成卡片
# v17：区分「有卡片」与「只有被排除的任务」，后台隐藏的应用不再因为看不到卡片被提前冻回去
# v18：任务表改为加锁 + 合并提交，知止在守护处理期间新登记的保护窗不会被覆盖；补「刚解冻宽限期」
# v19：前台判断改为三态（顶层 Activity / 窗口焦点 / 判断不了按在前台处理），卡片消失要连续三轮才算数
# v20：修正 dumpsys 子命令传参（此前一律取不到输出，前台与卡片判断全部失效）；进程消失时也只在前台明确为「否」才冻

export PATH=/system/bin:/system/xbin:$PATH
D=/data/local/tmp/zhizhi
T=$D/tasks
R=$D/results
L=$D/guard.log
S=$D/soffsec
M=$D/must
# 本轮处理开始时的任务表快照：收尾时拿它和文件对比，区分「知止新加的」「知止删掉的」
SN=$D/snap
# 任务表的改写锁：知止与守护都要拿，避免互相覆盖
TL=$D/tlock
# 刚解冻的宽限期：包名|用户|截止秒，任何一轮都不许在宽限期内把它冻回去
GR=$D/grace
# 卡片连续缺失的计数：包名|用户|最后更新秒|次数
MS=$D/miss

# 每行任务格式：包名|用户ID|完整uid|保护到的时间戳(秒)|保留启用的用户列表
# 用户ID 由知止直接给出，不再从 uid 反推，避免算错用户去冻别的东西。

# dumpsys 在个别机型上会卡住几十秒，必须给超时，否则整轮判断全停摆
# 子命令必须拆成独立参数：dumpsys "activity activities" 会被当成一个服务名，
# 直接返回 Can't find service，前台与卡片判断就全都成了「取不到」
dumpsys_to() {
  if command -v timeout >/dev/null 2>&1; then
    timeout 3 dumpsys $1 2>/dev/null
  else
    dumpsys $1 2>/dev/null
  fi
}

# 最近任务里有没有这个应用的卡片：1 有 / 0 没有 / 2 只有被排除的任务 / ? 取不到
# Task 行形如 Task{3466ce7 #20201 type=standard A=10155:com.xunmeng.pinduoduo}，
# 包名前面是冒号而不是斜杠，两种写法都要认
# 启动时带了「不进最近任务」标志的任务（后台隐藏）在转储里表现为 isExcluded=true：
# 这种应用本来就没有卡片可划，不能因为「没卡片」就当成已经退出，否则刚打开十几秒就被冻回去
card_state() {
  _out=$(dumpsys_to "activity recents")
  if [ -z "$_out" ]; then
    # dumpsys 偶尔被超时掐掉，再要一次，别把「取不到」当成「卡片没了」
    _out=$(dumpsys_to "activity recents")
  fi
  if [ -z "$_out" ]; then
    echo "?"
    return
  fi
  _excluded=$(printf '%s\n' "$_out" | awk '
    /RecentTaskInfo #[0-9]+:/ { cur=""; next }
    /^[ ]*id=[0-9]+/ { if (cur=="") { s=$0; sub(/^[ ]*id=/,"",s); sub(/[^0-9].*/,"",s); cur=s } }
    /isExcluded=true/ { if (cur!="") { print cur; cur="" } }')
  _ids=$(printf '%s\n' "$_out" | grep 'Task{' | grep -v 'mHiddenTasks' | grep -E "(/|:)$1([/} ]|$)" | sed -n 's/.*#\([0-9][0-9]*\).*/\1/p')
  _state=0
  for _tid in $_ids; do
    if [ -n "$_excluded" ] && printf '%s\n' "$_excluded" | grep -qx "$_tid"; then
      if [ "$_state" = "0" ]; then
        _state=2
      fi
      continue
    fi
    _state=1
    break
  done
  echo "$_state"
}

# 进程还在不在。uid 缺失也能判：包名 / u<user>_a<appid> / pidof 三路兜底
running() {
  _pkg=$1
  _uid=$2
  _user=$3

  case "$_uid" in
    ''|*[!0-9]*) _uid=0 ;;
  esac
  case "$_user" in
    ''|*[!0-9]*) _user=0 ;;
  esac

  # 1) 数字 uid 比对（最可靠，不受进程命名规则影响）
  if [ "$_uid" -gt 10000 ]; then
    if ps -A -o UID 2>/dev/null | awk -v id="$_uid" '$1==id{f=1;exit} END{exit !f}'; then
      return 0
    fi
    # 2) 任意一列出现 u<user>_a<appId>
    _app=$(($_uid % 100000))
    _sym="u${_user}_a${_app}"
    if ps -A 2>/dev/null | awk -v s="$_sym" '
          { for (i=1;i<=NF;i++) if (index($i,s)==1) {f=1; exit} }
          END { exit !f }'; then
      return 0
    fi
  fi

  # 3) 主用户兜底：pidof 直接按进程名找
  if [ "$_user" -eq 0 ] && pidof "$_pkg" >/dev/null 2>&1; then
    return 0
  fi

  return 1
}

# 应用是否在前台：1 在 / 0 不在 / ? 判断不了
# 顶层 Activity 是首选依据；取不到时退到窗口焦点（部分 ROM 只在这一处给包名）
front_state() {
  _f=$(dumpsys_to window | grep -m1 -E 'mCurrentFocus')
  if [ -z "$_f" ]; then
    _f=$(dumpsys_to window | grep -m1 -E 'mFocusedApp')
  fi
  if [ -z "$_f" ]; then
    _f=$(dumpsys_to "activity activities" | grep -m1 -E 'topResumedActivity')
  fi
  if [ -z "$_f" ]; then
    echo "?"
    return
  fi
  case "$_f" in
    *"$1"*) echo 1 ;;
    *) echo 0 ;;
  esac
}

# 应用正处于前台（顶层 Activity）时不要冻结，避免刚打开就被冻掉。
# 判断不了的时候按「在前台」处理：宁可晚一点回冻，也不能把正在用的应用冻掉
ontop() {
  [ "$(front_state "$1")" != "0" ]
}

# 卡片连续缺失的次数：单轮「没卡片」不能当结论，正在用的应用也可能一时取不到卡片
miss_bump() {
  _c=$(awk -F'|' -v p="$1" -v u="$2" '$1==p && $2==u {print $4; exit}' $MS 2>/dev/null)
  case "$_c" in
    ''|*[!0-9]*) _c=0 ;;
  esac
  _c=$((_c + 1))
  if [ -s $MS ]; then
    awk -F'|' -v p="$1" -v u="$2" '!($1==p && $2==u)' $MS > $MS.tmp 2>/dev/null
  else
    : > $MS.tmp
  fi
  printf '%s|%s|%s|%s\n' "$1" "$2" "$NOW" "$_c" >> $MS.tmp
  mv -f $MS.tmp $MS 2>/dev/null
  echo "$_c"
}

miss_clear() {
  [ -s $MS ] || return 0
  awk -F'|' -v p="$1" -v u="$2" '!($1==p && $2==u)' $MS > $MS.tmp 2>/dev/null && mv -f $MS.tmp $MS 2>/dev/null
}

# 节流日志：同一类信息最多每 8 秒写一行，避免刷满日志
note() {
  if [ $((NOW - _lastNote)) -ge 8 ]; then
    echo "$(date +%H:%M:%S) $*" >> $L
    _lastNote=$NOW
  fi
}

# 任务表改写锁：mkdir 是原子的，抢不到就短促重试
tlock() {
  _i=0
  while [ $_i -lt 40 ]; do
    if mkdir $TL 2>/dev/null; then return 0; fi
    _i=$((_i + 1))
    sleep 0.1
  done
  return 1
}

tunlock() {
  rmdir $TL 2>/dev/null
}

# 这个应用是否还在「刚解冻」的宽限期里
in_grace() {
  [ -s $GR ] || return 1
  awk -F'|' -v p="$1" -v u="$2" -v n="$NOW" \
    '$1==p && $2==u && ($3+0)>n {f=1; exit} END{exit !f}' $GR 2>/dev/null
}

# 宽限期清单只在攒得多的时候清一次：知止随时会往里追加，
# 每轮都重写这个文件，刚追加的那一行可能正好落在改写中间被删掉
trim_grace() {
  [ -s $GR ] || return 0
  _gc=$(grep -c . $GR 2>/dev/null)
  case "$_gc" in
    ''|*[!0-9]*) return 0 ;;
  esac
  if [ "$_gc" -lt 40 ]; then return 0; fi
  awk -F'|' -v n="$NOW" '($3+0)>n' $GR > $GR.tmp 2>/dev/null && mv -f $GR.tmp $GR 2>/dev/null
}

# 卡片缺失计数只在攒得多的时候清一次
trim_miss() {
  [ -s $MS ] || return 0
  _n=$(grep -c . $MS 2>/dev/null)
  case "$_n" in
    ''|*[!0-9]*) return 0 ;;
  esac
  if [ "$_n" -lt 30 ]; then return 0; fi
  awk -F'|' -v n="$NOW" '($3+0) > n - 120' $MS > $MS.tmp 2>/dev/null && mv -f $MS.tmp $MS 2>/dev/null
}

# 提交本轮任务表。
# 知止随时会重写这个文件（登记保护窗、撤销任务），直接用本轮算出来的内容覆盖，
# 会把它刚写进去的保护窗抹掉，表现就是「刚解冻一秒又被冻回去」。
# 所以按快照做三方合并：知止新加的行照抄，知止删掉的行跟着删，其余以本轮判断为准。
commit_tasks() {
  [ -f $D/next ] || return 0
  tlock
  _m=$D/next.m
  cp -f $D/next $_m 2>/dev/null
  [ -f $_m ] || : > $_m
  # 1) 知止已经删掉的任务，本轮也删掉；同一条任务以更晚的保护期为准
  : > $_m.2
  while IFS='|' read -r _kp _ku _kx _kp2 _kk; do
    [ -z "$_kp" ] && continue
    _cur=$(grep -m1 -F -- "$_kp|$_ku|" $T 2>/dev/null)
    # 任务表里找不到这一行也照样保留：这张表由知止负责删除，脚本这边
    # 一旦读到的是一瞬间的空表，就会把还在等的任务全丢光，之后再没人回冻
    _cprot=$(printf '%s' "$_cur" | cut -d'|' -f4)
    case "$_cprot" in
      ''|*[!0-9]*) _cprot=0 ;;
    esac
    case "$_kp2" in
      ''|*[!0-9]*) _kp2=0 ;;
    esac
    if [ "$_cprot" -gt "$_kp2" ]; then _kp2=$_cprot; fi
    printf '%s|%s|%s|%s|%s\n' "$_kp" "$_ku" "$_kx" "$_kp2" "$_kk" >> $_m.2
  done < $_m
  # 2) 知止在这一轮期间新登记的任务，整行以知止写的为准
  if [ -s $T ] && [ -s $SN ]; then
    while IFS='|' read -r _np _nu _nx _np2 _nk; do
      [ -z "$_np" ] && continue
      if grep -qF -- "$_np|$_nu|" $SN 2>/dev/null; then continue; fi
      awk -F'|' -v p="$_np" -v u="$_nu" '!($1==p && $2==u)' $_m.2 > $_m.3 2>/dev/null
      [ -f $_m.3 ] && mv -f $_m.3 $_m.2
      printf '%s|%s|%s|%s|%s\n' "$_np" "$_nu" "$_nx" "$_np2" "$_nk" >> $_m.2
    done < $T
  elif [ -s $T ]; then
    # 快照空着（上一轮还没跑过）：把文件里的行全部当作新登记
    while IFS='|' read -r _np _nu _nx _np2 _nk; do
      [ -z "$_np" ] && continue
      printf '%s|%s|%s|%s|%s\n' "$_np" "$_nu" "$_nx" "$_np2" "$_nk" >> $_m.2
    done < $T
  fi
  mv -f $_m.2 $T 2>/dev/null
  rm -f $D/next $_m $_m.2 $_m.3 2>/dev/null
  tunlock
}

# 冻结指定用户，并恢复被连带禁用的其它用户
# ColorOS 上 --user 999 会把主用户同包一起禁掉，这里按 keep 列表修回来
freeze_user() {
  _pkg=$1
  _user=$2
  _keep=$3
  _uid=$4

  # 动手前最后确认一次：应用已经到前台就别冻，刚点开被冻回去就是这么来的
  if ontop "$_pkg"; then
    echo "$(date +%H:%M:%S) skip-ontop $_pkg user=$_user" >> $L
    printf '%s|%s|%s|0|%s\n' "$_pkg" "$_user" "$_uid" "$_keep" >> $D/next
    return 1
  fi

  # 已经是禁用状态（另一路先冻了），直接当作成功
  if pm list packages -d --user $_user "$_pkg" 2>/dev/null | grep -q "package:$_pkg"; then
    echo "$_pkg|$_user|OK" >> $R
    return 0
  fi

  # 禁用偶尔会失败（包状态正在切换、pm 与 ActivityManager 抢锁），给一次重试
  _out=$(pm disable-user --user $_user "$_pkg" 2>&1)
  case "$_out" in
    *disabled*) ;;
    *)
      sleep 1
      _out=$(pm disable-user --user $_user "$_pkg" 2>&1)
      ;;
  esac

  case "$_out" in
    *disabled*)
      # 禁用不会杀掉还在跑的缓存进程，手动收尾
      am force-stop --user $_user "$_pkg" >/dev/null 2>&1
      echo "$_pkg|$_user|OK" >> $R
      ;;
    *)
      # 把 pm 的原话留下来，失败原因（受保护、权限不足等）一看就知道
      echo "$(date +%H:%M:%S) freeze-failed $_pkg user=$_user msg=$(printf '%s' "$_out" | tr '\n' ' ' | cut -c1-120)" >> $L
      echo "$_pkg|$_user|FAIL" >> $R
      # 失败不撤任务：给个短保护期留在表里，下一轮继续试。
      # 一失败就把行丢掉的话，知止那边一撤任务就再也没人盯它了
      printf '%s|%s|%s|%s|%s\n' "$_pkg" "$_user" "$_uid" "$((NOW + 5))" "$_keep" >> $D/next
      return 1
      ;;
  esac

  for _u in $(pm list users 2>/dev/null | sed -n 's/.*UserInfo{\([0-9]*\):.*/\1/p'); do
    case ",$_keep," in
      *",$_u,"*) continue ;;
    esac
    if pm list packages -d --user $_u "$_pkg" 2>/dev/null | grep -q "package:$_pkg"; then
      pm enable --user $_u "$_pkg" >/dev/null 2>&1
      echo "$(date +%H:%M:%S) restore $_pkg user=$_u (collateral)" >> $L
    fi
  done
  return 0
}

# 单实例：先抢锁目录，抢不到就说明已经有一个守护在跑，直接退出
LOCK=$D/lock
if ! mkdir "$LOCK" 2>/dev/null; then
  _old=$(cat $D/pid 2>/dev/null)
  if [ -n "$_old" ] && kill -0 "$_old" 2>/dev/null; then
    exit 0
  fi
  # 上一个进程已经没了，锁是残留，清掉重抢
  rm -rf "$LOCK" 2>/dev/null
  mkdir "$LOCK" 2>/dev/null || exit 0
fi

on_exit() {
  if [ "$(cat $D/pid 2>/dev/null)" = "$$" ]; then
    rm -f $D/pid
  fi
  rm -rf "$LOCK" 2>/dev/null
}
trap on_exit EXIT INT TERM HUP

echo $$ > $D/pid
echo "$(date +%H:%M:%S) guard start pid=$$" >> $L

TICK=0
# 熄屏起始时刻（Unix 秒），空字符串表示屏幕是亮的
SCR_AT=""
# on / off / ?（取不到状态时保持上一次的判断）
SCR_STATE="?"
# 亮屏时补做「熄屏已经超时」的那一次全冻
CATCHUP=0
_lastNote=0
_lastBeat=0

while [ -f $D/enable ]; do
  NOW=$(date +%s)
  TICK=$((TICK + 1))

  # 兜底单实例：pid 文件被别人接管说明已经起了新的一任，
  # 两任同时跑会互相覆盖任务表，一个提交空表另一个就再也没任务可冻
  _pidnow=$(cat $D/pid 2>/dev/null)
  if [ -n "$_pidnow" ] && [ "$_pidnow" != "$$" ] && kill -0 "$_pidnow" 2>/dev/null; then
    echo "$(date +%H:%M:%S) guard $$ exit (pid owned by $_pidnow)" >> $L
    exit 0
  fi

  # 熄屏秒数先读出来：屏幕状态判断、心跳与到点计算都要用
  _secs=$(cat $S 2>/dev/null)
  case "$_secs" in
    ''|*[!0-9]*) _secs=0 ;;
  esac

  # 每三轮回查一次屏幕状态：dumpsys power 较重，不必每轮都跑
  if [ $((TICK % 3)) -eq 1 ]; then
    _wake=$(dumpsys_to power | grep -m1 -o 'mWakefulness=[A-Za-z]*' | sed 's/.*=//')
    case "$_wake" in
      Awake|Dreaming)
        if [ "$SCR_STATE" = "off" ] && [ -n "$SCR_AT" ] && [ "$_secs" -gt 0 ]; then
          # 设备休眠时脚本跑不动，熄屏时长可能已经越过设定值：
          # 亮屏这一刻先补一次全冻，再清掉熄屏标记，否则这一晚会白等
          if [ $((NOW - SCR_AT)) -ge "$_secs" ]; then
            CATCHUP=1
          fi
        fi
        if [ "$SCR_STATE" != "on" ]; then
          echo "$(date +%H:%M:%S) screen on" >> $L
        fi
        SCR_STATE="on"
        SCR_AT=""
        # 屏幕亮着时熄屏标记一律作废，避免 App 被杀后残留标记把正在用的应用冻掉
        rm -f $D/soff
        ;;
      Asleep|Dozing|Sleep)
        if [ -z "$SCR_AT" ]; then
          SCR_AT=$NOW
          echo "$(date +%H:%M:%S) screen off" >> $L
          # 顺手把知止的前台服务叫起来：脚本自己可能被设备休眠挂住，
          # 知止起来后会用精确闹钟再兜一层，两条路总有一条能冻上
          am start-foreground-service -n cn.memoryzy.zhizhi/.service.ReFreezeService >/dev/null 2>&1 &
        fi
        SCR_STATE="off"
        ;;
      *)
        # 拿不到状态时保持原样，避免误判
        ;;
    esac
  fi

  # 心跳：诊断页能看到守护是否还活着、当前判断成什么状态。没有任务时也要写，
  # 否则「守护在跑但闲着」和「守护已经没了」在日志里分不出来
  if [ $((NOW - _lastBeat)) -ge 30 ]; then
    echo "$(date +%H:%M:%S) alive tasks=$(grep -c . $T 2>/dev/null) must=$(grep -c . $M 2>/dev/null) screen=$SCR_STATE secs=$(cat $S 2>/dev/null)" >> $L
    _lastBeat=$NOW
  fi

  # 本轮开始前给任务表拍个快照，处理期间知止改动它也能在收尾时对齐
  tlock
  cp -f $T $SN 2>/dev/null
  tunlock
  rm -f $SN.tmp
  [ -f $SN ] || : > $SN
  trim_grace
  trim_miss
  : > $D/next

  # 隐藏应用保冻：清单里的应用只要还处于启用状态，就说明有人把它放开了，
  # 而它没有守护任务（临时解冻会写进 tasks），这里直接冻回去。
  # 每 5 轮查一次就够，pm 列表本身也要花时间
  if [ $((TICK % 5)) -eq 1 ] && [ -s $M ]; then
    while IFS='|' read -r PKG USER UID KEEP; do
      if [ -z "$PKG" ] || [ -z "$USER" ]; then
        continue
      fi
      # 有任务的是临时解冻，交给任务那条路处理
      if grep -qF -- "$PKG|$USER|" $SN 2>/dev/null; then
        continue
      fi
      # 刚解冻的宽限期里一律不动：任务表还没写进来之前也不许动手
      if in_grace "$PKG" "$USER"; then
        continue
      fi
      if ontop "$PKG"; then
        continue
      fi
      if pm list packages -d --user "$USER" "$PKG" 2>/dev/null | grep -q "package:$PKG"; then
        continue
      fi
      echo "$(date +%H:%M:%S) freeze $PKG user=$USER (hidden keep)" >> $L
      freeze_user "$PKG" "$USER" "$KEEP" "$UID"
    done < "$M"
  fi

  if [ ! -s $SN ]; then
    # 没有任务时也要把空表提交回去：知止撤销任务后任务表该跟着清空
    commit_tasks
    sleep 2
    continue
  fi

  # 熄屏到点时刻：脚本自己按熄屏起点 + 设定秒数算；App 活着时另外写一个更早的到点时刻
  DUE=0
  if [ "$SCR_STATE" = "off" ] && [ "$_secs" -gt 0 ] && [ -n "$SCR_AT" ]; then
    DUE=$((SCR_AT + _secs))
  fi
  if [ "$SCR_STATE" = "off" ] && [ -f $D/soff ]; then
    _soff=$(cat $D/soff 2>/dev/null)
    case "$_soff" in
      ''|*[!0-9]*) _soff=0 ;;
    esac
    if [ "$_soff" -gt 0 ] && { [ "$DUE" -eq 0 ] || [ "$_soff" -lt "$DUE" ]; }; then
      DUE=$_soff
    fi
  fi

  # 亮屏补做：熄屏期间脚本没跑上，到点判断已经过期，这里直接按「已到点」处理
  if [ "$CATCHUP" -eq 1 ]; then
    DUE=$NOW
  fi

  # 熄屏满设定时间：不看进程、不看卡片，任务全部冻掉
  if [ "$DUE" -gt 0 ] && [ "$NOW" -ge "$DUE" ]; then
    if [ "$CATCHUP" -eq 1 ]; then
      echo "$(date +%H:%M:%S) catch-up freeze (screen on after due)" >> $L
      CATCHUP=0
    fi
    while IFS='|' read -r PKG USER UID PROT KEEP; do
      if [ -z "$PKG" ] || [ -z "$USER" ]; then
        continue
      fi
      echo "$(date +%H:%M:%S) freeze $PKG user=$USER (screen off due)" >> $L
      freeze_user "$PKG" "$USER" "$KEEP" "$UID"
    done < "$SN"
    rm -f $D/soff
    commit_tasks
    sleep 1
    continue
  fi

  while IFS='|' read -r PKG USER UID PROT KEEP; do
    if [ -z "$PKG" ] || [ -z "$USER" ]; then
      continue
    fi

    # 保护期：刚启动的应用给几秒缓冲
    if [ -n "$PROT" ] && [ "$PROT" -gt "$NOW" ]; then
      echo "$PKG|$USER|$UID|$PROT|$KEEP" >> $D/next
      continue
    fi

    # 前台一律不动：这一条必须放在进程判断之前。
    # 刚点开应用时进程可能还没起来，卡片也还没生成，只有「顶层 Activity」是可信的，
    # 先判进程就会把正在启动的应用当成已退出冻掉。
    # 判断不了前台时按「在前台」处理，宁晚不误
    _front=$(front_state "$PKG")
    if [ "$_front" != "0" ]; then
      note "keep-front($_front) $PKG"
      miss_clear "$PKG" "$USER"
      echo "$PKG|$USER|$UID|0|$KEEP" >> $D/next
      continue
    fi

    # 进程已经不在就先冻：最近任务里还留着卡片（点 Home 退出、卡片没划掉）不代表应用在用，
    # 拿卡片当唯一的保留理由会让任务一直挂着，一晚上都冻不回去
    if ! running "$PKG" "$UID" "$USER"; then
      sleep 1
      # 进程不在、并且确认它确实不在前台才冻：前台判断不了时不要动手，
      # 宁可交给下一轮，也不能把正在用的应用冻掉
      if ! running "$PKG" "$UID" "$USER" && [ "$(front_state "$PKG")" = "0" ]; then
        echo "$(date +%H:%M:%S) freeze $PKG user=$USER (process gone)" >> $L
        miss_clear "$PKG" "$USER"
        freeze_user "$PKG" "$USER" "$KEEP" "$UID"
        continue
      fi
    fi

    _card=$(card_state "$PKG")
    if [ "$_card" = "1" ]; then
      note "keep-card $PKG"
      miss_clear "$PKG" "$USER"
      echo "$PKG|$USER|$UID|0|$KEEP" >> $D/next
      continue
    fi

    # 后台隐藏的应用本来就没有卡片可划，只有进程真的没了才冻，
    # 不能按「没卡片」处理，否则刚打开十几秒就被冻回去
    if [ "$_card" = "2" ]; then
      note "keep-excluded $PKG"
      miss_clear "$PKG" "$USER"
      echo "$PKG|$USER|$UID|0|$KEEP" >> $D/next
      continue
    fi

    if [ "$_card" = "0" ]; then
      # 卡片消失要连续几轮都成立才算数：正在用的应用偶尔会一时取不到卡片，
      # 单轮判定会把还在前台的应用直接冻掉
      _miss=$(miss_bump "$PKG" "$USER")
      if [ "$_miss" -lt 3 ]; then
        note "keep-miss$_miss $PKG"
        echo "$PKG|$USER|$UID|0|$KEEP" >> $D/next
        continue
      fi
      sleep 2
      _card2=$(card_state "$PKG")
      _front2=$(front_state "$PKG")
      if [ "$_card2" = "1" ] || [ "$_card2" = "2" ] || [ "$_front2" != "0" ]; then
        note "keep-recheck $PKG"
        echo "$PKG|$USER|$UID|0|$KEEP" >> $D/next
        continue
      fi
      echo "$(date +%H:%M:%S) freeze $PKG user=$USER (card swiped, miss=$_miss)" >> $L
      miss_clear "$PKG" "$USER"
      freeze_user "$PKG" "$USER" "$KEEP" "$UID"
      continue
    fi

    # 取不到最近任务、进程也还活着：当作在用，不动
    note "keep-unknown-card $PKG"
    miss_clear "$PKG" "$USER"
    echo "$PKG|$USER|$UID|0|$KEEP" >> $D/next
  done < "$SN"

  # 日志别无限长
  if [ -f $L ] && [ $(wc -c < $L) -gt 32768 ]; then
    tail -n 100 $L > $L.tmp && mv -f $L.tmp $L
  fi

  # 只有本轮确实写出了新任务文件才提交，避免并发/被清目录时刷 mv 报错
  if [ -f $D/next ]; then
    commit_tasks
  fi
  sleep 1
done

on_exit