#!/system/bin/sh
# 知止 后台回冻守护 v17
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

export PATH=/system/bin:/system/xbin:$PATH
D=/data/local/tmp/zhizhi
T=$D/tasks
R=$D/results
L=$D/guard.log
S=$D/soffsec
M=$D/must

# 每行任务格式：包名|用户ID|完整uid|保护到的时间戳(秒)|保留启用的用户列表
# 用户ID 由知止直接给出，不再从 uid 反推，避免算错用户去冻别的东西。

# dumpsys 在个别机型上会卡住几十秒，必须给超时，否则整轮判断全停摆
dumpsys_to() {
  if command -v timeout >/dev/null 2>&1; then
    timeout 3 dumpsys "$1" 2>/dev/null
  else
    dumpsys "$1" 2>/dev/null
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

# 应用正处于前台（顶层 Activity）时不要冻结，避免刚打开就被冻掉
ontop() {
  dumpsys_to "activity activities" | grep -m1 -E 'topResumedActivity|mResumedActivity' | grep -q "$1"
}

# 节流日志：同一类信息最多每 8 秒写一行，避免刷满日志
note() {
  if [ $((NOW - _lastNote)) -ge 8 ]; then
    echo "$(date +%H:%M:%S) $*" >> $L
    _lastNote=$NOW
  fi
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

  # 隐藏应用保冻：清单里的应用只要还处于启用状态，就说明有人把它放开了，
  # 而它没有守护任务（临时解冻会写进 tasks），这里直接冻回去。
  # 每 5 轮查一次就够，pm 列表本身也要花时间
  if [ $((TICK % 5)) -eq 1 ] && [ -s $M ]; then
    while IFS='|' read -r PKG USER UID KEEP; do
      if [ -z "$PKG" ] || [ -z "$USER" ]; then
        continue
      fi
      # 有任务的是临时解冻，交给任务那条路处理
      if grep -q "^$PKG|$USER|" $T 2>/dev/null; then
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

  if [ ! -s $T ]; then
    sleep 2
    continue
  fi

  : > $D/next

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
    done < "$T"
    rm -f $D/soff
    mv -f $D/next $T 2>/dev/null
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
    # 先判进程就会把正在启动的应用当成已退出冻掉
    if ontop "$PKG"; then
      note "keep-ontop $PKG"
      echo "$PKG|$USER|$UID|0|$KEEP" >> $D/next
      continue
    fi

    # 进程已经不在就先冻：最近任务里还留着卡片（点 Home 退出、卡片没划掉）不代表应用在用，
    # 拿卡片当唯一的保留理由会让任务一直挂着，一晚上都冻不回去
    if ! running "$PKG" "$UID" "$USER"; then
      sleep 1
      if ! running "$PKG" "$UID" "$USER" && ! ontop "$PKG"; then
        echo "$(date +%H:%M:%S) freeze $PKG user=$USER (process gone)" >> $L
        freeze_user "$PKG" "$USER" "$KEEP" "$UID"
        continue
      fi
    fi

    _card=$(card_state "$PKG")
    if [ "$_card" = "1" ]; then
      note "keep-card $PKG"
      echo "$PKG|$USER|$UID|0|$KEEP" >> $D/next
      continue
    fi

    # 后台隐藏的应用本来就没有卡片可划，只有进程真的没了才冻，
    # 不能按「没卡片」处理，否则刚打开十几秒就被冻回去
    if [ "$_card" = "2" ]; then
      note "keep-excluded $PKG"
      echo "$PKG|$USER|$UID|0|$KEEP" >> $D/next
      continue
    fi

    if [ "$_card" = "0" ]; then
      # 卡片没了再确认一次，避免 dumpsys 抖动导致误冻
      sleep 2
      _card2=$(card_state "$PKG")
      if [ "$_card2" = "1" ] || [ "$_card2" = "2" ] || ontop "$PKG"; then
        note "keep-recheck $PKG"
        echo "$PKG|$USER|$UID|0|$KEEP" >> $D/next
        continue
      fi
      echo "$(date +%H:%M:%S) freeze $PKG user=$USER (card swiped)" >> $L
      freeze_user "$PKG" "$USER" "$KEEP" "$UID"
      continue
    fi

    # 取不到最近任务、进程也还活着：当作在用，不动
    note "keep-unknown-card $PKG"
    echo "$PKG|$USER|$UID|0|$KEEP" >> $D/next
  done < "$T"

  # 日志别无限长
  if [ -f $L ] && [ $(wc -c < $L) -gt 32768 ]; then
    tail -n 100 $L > $L.tmp && mv -f $L.tmp $L
  fi

  # 只有本轮确实写出了新任务文件才替换，避免并发/被清目录时刷 mv 报错
  if [ -f $D/next ]; then
    mv -f $D/next $T 2>/dev/null
  fi
  sleep 1
done

on_exit