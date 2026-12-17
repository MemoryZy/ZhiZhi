#!/system/bin/sh
# 知止 后台回冻守护 v8
# 由 Shizuku 以 shell 身份拉起，独立于知止 App 进程
# v7：dumpsys 全部加超时，避免个别机型卡住整轮；最近任务只认 Task{ 行
# v8：支持熄屏到点全冻（读 soff 时间戳），App 进程被回收后仍能按设定时间回冻

export PATH=/system/bin:/system/xbin:$PATH
D=/data/local/tmp/zhizhi
T=$D/tasks
R=$D/results
L=$D/guard.log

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

# $1=包名 $2=完整uid $3=用户ID
alive() {
  _app=$(($2%100000))
  _sym="u${3}_a${_app}"

  # 1) 数字 uid 比对（最可靠，不受进程命名规则影响）
  if [ "$2" -gt 10000 ]; then
    if ps -A -o UID 2>/dev/null | awk -v id="$2" '$1==id{f=1;exit} END{exit !f}'; then
      return 0
    fi
  fi

  # 2) 任意一列出现 u<user>_a<appId>（兼容 ps 不支持 -o 的机型）
  if ps -A 2>/dev/null | awk -v s="$_sym" '
        { for (i=1;i<=NF;i++) if (index($i,s)==1) {f=1; exit} }
        END { exit !f }'; then
    return 0
  fi

  # 3) 主用户兜底：pidof 直接按进程名找
  if [ "$3" -eq 0 ] && pidof "$1" >/dev/null 2>&1; then
    return 0
  fi

  return 1
}

# 任务栈里是否还有这个应用（用户没划掉卡片就为真）
# 拿不到 dumpsys 内容时返回真：宁可多等，也不误冻正在用的应用
has_task() {
  _out=$(dumpsys_to "activity recents")
  if [ -z "$_out" ]; then
    return 0
  fi
  # 只认任务行：整份 dump 里还会出现别处的包名，混在一起会误判成「卡片还在」
  printf '%s' "$_out" | grep 'Task{' | grep -q "$1/"
}

# 应用正处于前台时不要冻结，避免刚打开就被冻掉
ontop() {
  dumpsys_to "activity activities" | grep -m1 -E 'topResumedActivity|mResumedActivity' | grep -q "$1"
}

# 冻结指定用户，并恢复被连带禁用的其它用户
# ColorOS 上 --user 999 会把主用户同包一起禁掉，这里按 keep 列表修回来
freeze_user() {
  _pkg=$1
  _user=$2
  _keep=$3

  # 禁用偶尔会失败（包状态正在切换、pm 与 ActivityManager 抢锁），给一次重试
  if ! pm disable-user --user $_user "$_pkg" >/dev/null 2>&1; then
    sleep 1
  fi

  if pm disable-user --user $_user "$_pkg" >/dev/null 2>&1; then
    # 禁用不会杀掉还在跑的缓存进程，手动收尾
    am force-stop --user $_user "$_pkg" >/dev/null 2>&1
    echo "$_pkg|$_user|OK" >> $R
  else
    echo "$_pkg|$_user|FAIL" >> $R
    return 1
  fi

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

while [ -f $D/enable ]; do
  if [ ! -s $T ]; then
    sleep 2
    continue
  fi

  NOW=$(date +%s)
  : > $D/next

  # 熄屏到点：App 进程可能已被系统回收，只有脚本还在。到点后不看进程和卡片，直接全冻，
  # 这是「熄屏 N 秒回冻」的最后一道保险（闹钟唤醒 App 那条路径可能被厂商拦掉）
  if [ -f $D/soff ]; then
    _due=$(cat $D/soff 2>/dev/null)
    case "$_due" in
      ''|*[!0-9]*) _due=0 ;;
    esac
    if [ "$_due" -gt 0 ] && [ "$NOW" -ge "$_due" ]; then
      while IFS='|' read -r PKG USER UID PROT KEEP; do
        if [ -z "$PKG" ] || [ -z "$USER" ]; then
          continue
        fi
        echo "$(date +%H:%M:%S) freeze $PKG user=$USER (screen off due)" >> $L
        freeze_user "$PKG" "$USER" "$KEEP"
      done < "$T"
      rm -f $D/soff
      mv -f $D/next $T 2>/dev/null
      sleep 1
      continue
    fi
  fi

  while IFS='|' read -r PKG USER UID PROT KEEP; do
    if [ -z "$PKG" ] || [ -z "$USER" ]; then
      continue
    fi

    # uid 没解析出来就不动：宁可这轮不冻，也要保证冻的是对的用户
    if [ -z "$UID" ] || [ "$UID" -le 0 ]; then
      echo "$(date +%H:%M:%S) skip-no-uid $PKG user=$USER" >> $L
      echo "$PKG|$USER|$UID|$PROT|$KEEP" >> $D/next
      continue
    fi

    # 保护期：刚启动的应用给几秒缓冲
    if [ -n "$PROT" ] && [ "$PROT" -gt "$NOW" ]; then
      echo "$PKG|$USER|$UID|$PROT|$KEEP" >> $D/next
      continue
    fi

    # 前台一律不动
    if ontop "$PKG"; then
      echo "$PKG|$USER|$UID|0|$KEEP" >> $D/next
      continue
    fi

    if alive "$PKG" "$UID" "$USER"; then
      # 进程还在：看看任务卡还在不在。卡片被划掉 + 进程只是残留缓存，就该回冻
      if has_task "$PKG"; then
        echo "$PKG|$USER|$UID|0|$KEEP" >> $D/next
        continue
      fi
      sleep 2
      if has_task "$PKG" || ontop "$PKG"; then
        echo "$PKG|$USER|$UID|0|$KEEP" >> $D/next
        continue
      fi
      echo "$(date +%H:%M:%S) freeze $PKG user=$USER uid=$UID keep=$KEEP (card swiped, cached proc)" >> $L
      freeze_user "$PKG" "$USER" "$KEEP"
      continue
    fi

    # 二次确认，避免 ps 偶发失败导致误冻
    sleep 1
    if alive "$PKG" "$UID" "$USER"; then
      echo "$PKG|$USER|$UID|0|$KEEP" >> $D/next
      continue
    fi

    echo "$(date +%H:%M:%S) freeze $PKG user=$USER uid=$UID keep=$KEEP" >> $L
    freeze_user "$PKG" "$USER" "$KEEP"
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