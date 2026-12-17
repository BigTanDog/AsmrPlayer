#!/usr/bin/env bash
# 绕开 HyperOS 的安装限制（INSTALL_FAILED_USER_RESTRICTED），走 PackageInstaller 界面自动点确认。
#
# 用法：./tools/adb_install.sh [apk路径]
# 多设备时先设 ANDROID_SERIAL=<serial>。
#
# HyperOS V816 的安装流程（缺一步就装不上）：
#   0) 「安装包扫描中，请稍候」——此时界面上什么都没有，必须等
#   1) 是否允许「Shell」安装应用      → 允许（同一来源点过一次后不再出现）
#   2) 未查询到此应用的 ICP 备案信息  → 继续安装
#   3) 已了解此应用未经安全检测      → 先勾选，按钮才从禁用变可点
#      首次安装按钮叫「继续安装」，覆盖安装叫「继续更新」
#
# 两个曾经踩过的坑，别再踩：
#   a) 固定 sleep 2 秒 → 界面还在扫描，点击全落空。必须轮询。
#   b) 坐标用 awk -F'[][,]' 解析 bounds="[x1,y1][x2,y2]"：`][` 是两个连续分隔符，
#      会在中间多出一个空字段，算出 (25,730) 而不是 (270,1008)，点击永远打偏。
#      必须用 sed 按 4 个捕获组取，见 center_of()。
set -u
export MSYS_NO_PATHCONV=1

ADB="${ADB:-adb}"
APK="${1:-app/build/outputs/apk/debug/app-debug.apk}"
# 可用 PKG 覆盖：release 验证包（-PasmrTestSuffix）的包名是 com.localmusic.asmr.rel
PKG="${PKG:-com.localmusic.asmr}"
REMOTE=/sdcard/Download/_wb_install.apk
UIXML=/sdcard/_ui_dump.xml
LOCAL_UI=./_ui_dump.xml

# 点这些文案，按顺序尝试。勾选框必须排在「继续更新/继续安装」之前。
LABELS=(
  "已了解此应用未经安全检测"
  "继续更新"
  "继续安装"
  "允许"
  "仍要安装"
  "安装"
)

[ -f "$APK" ] || { echo "APK not found: $APK"; exit 1; }

# lastUpdateTime 用来区分「本来就在」和「这次刚装好」：
# 只看 pm list packages 会在重复安装时立刻通过，把「什么都没做」误报成成功。
update_time() {
  "$ADB" shell dumpsys package "$PKG" 2>/dev/null | tr -d '\r' \
    | grep -m1 "lastUpdateTime" | sed 's/.*lastUpdateTime=//'
}

dump_ui() {
  "$ADB" shell uiautomator dump --compressed "$UIXML" >/dev/null 2>&1 || return 1
  "$ADB" pull "$UIXML" "$LOCAL_UI" >/dev/null 2>&1 || return 1
  [ -f "$LOCAL_UI" ]
}

# bounds="[x1,y1][x2,y2]" → "cx cy"
center_of() {
  sed -n 's/.*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/p' \
    | awk 'NF==4 { printf "%d %d", ($1+$3)/2, ($2+$4)/2 }'
}

# 在当前 dump 里找 text="$1" 的节点并点它中心；找不到返回 1
tap_loaded() {
  local line xy
  line=$(tr '>' '\n' < "$LOCAL_UI" | grep -F "text=\"$1\"" | head -1)
  [ -z "$line" ] && return 1

  # 「已了解此应用未经安全检测」是复选框：系统记住了上次的勾选状态，
  # 再点一次会把它**取消**掉，「继续更新」按钮又变回禁用 —— 安装就卡在这里。
  if [ "$1" = "已了解此应用未经安全检测" ] && already_checked "$1"; then
    return 1
  fi

  xy=$(echo "$line" | center_of)
  [ -z "$xy" ] && return 1
  echo "    tap '$1' at $xy"
  # shellcheck disable=SC2086
  "$ADB" shell input tap $xy
  return 0
}

# 该文案对应的节点是否已经处于勾选状态
already_checked() {
  tr '>' '\n' < "$LOCAL_UI" | grep -F "text=\"$1\"" | grep -q 'checked="true"'
}

BEFORE=$(update_time)

echo "[1/4] push $APK"
"$ADB" push "$APK" "$REMOTE" >/dev/null 2>&1 || { echo "push failed"; exit 1; }

echo "[2/4] launch installer"
"$ADB" shell am force-stop com.miui.packageinstaller >/dev/null 2>&1
"$ADB" shell am start -a android.intent.action.VIEW \
  -d "file://$REMOTE" -t application/vnd.android.package-archive >/dev/null 2>&1

echo "[3/4] confirm dialogs"
declare -A TAPPED=()

for _ in $(seq 1 20); do
  NOW=$(update_time)
  [ -n "$NOW" ] && [ "$NOW" != "$BEFORE" ] && break

  # 一轮最多点 4 下：覆盖安装需要「勾选 + 继续更新」两下，首次安装是「继续安装」+「允许」
  for _ in $(seq 1 4); do
    dump_ui || break
    tapped=""
    for label in "${LABELS[@]}"; do
      # 同一个文案在本次流程里只点一次：
      # 勾选框被反复点会把已勾上的又点掉，然后永远卡在「已了解此应用未经安全检测」上
      [ -n "${TAPPED[$label]:-}" ] && continue
      if tap_loaded "$label"; then
        TAPPED[$label]=1
        tapped="$label"
        break
      fi
    done
    [ -z "$tapped" ] && break
    sleep 1.5
  done
  sleep 1
done

echo "[4/4] verify"
sleep 2
AFTER=$(update_time)
if [ -n "$AFTER" ] && [ "$AFTER" != "$BEFORE" ]; then
  VERSION=$("$ADB" shell dumpsys package "$PKG" 2>/dev/null | grep -m1 versionName | tr -d '\r' | sed 's/.*versionName=//')
  echo "OK installed, versionName=$VERSION, lastUpdateTime=$AFTER"
  rm -f "$LOCAL_UI"
  exit 0
else
  echo "FAILED - 未能确认安装（lastUpdateTime 未变化：${BEFORE:-<空>}）"
  exit 1
fi
