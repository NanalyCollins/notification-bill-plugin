#!/system/bin/sh
# 从联通 App 的 WebView Cookies 库直接读明文 Cookie，注入 balbar（SystemUI 自动刷新面板）。
# 不需要抓包、不需要证书、不需要重启。用法（root）：sh refresh-cookie.sh
PKG=com.sinovatech.unicom.ui
P=$(pidof $PKG | awk '{print $1}')
if [ -z "$P" ]; then
  monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  sleep 8
  P=$(pidof $PKG | awk '{print $1}')
fi
if [ -z "$P" ]; then echo "联通 App 未运行，且启动失败"; exit 1; fi
DB=/proc/$P/root/data/data/$PKG/app_webview/Default/Cookies
TMP=/data/local/tmp/uc_cookies.db
T=/data/local/tmp/uc_cookie.txt
cp -f "$DB" "$TMP" 2>/dev/null || { echo "复制 Cookies 库失败"; exit 2; }
cp -f "$DB-journal" "$TMP-journal" 2>/dev/null
sqlite3 "$TMP" "select name||'='||value from cookies where host_key in ('.10010.com','m.client.10010.com','.m.client.10010.com') and length(value)>0 order by host_key,name" > $T
N=$(wc -l < $T)
C=$(awk '{printf "%s%s",(NR>1?"; ":""),$0} END{print ""}' $T)
AID=$(grep -o "d_deviceCode=[0-9a-f]*" $T | head -1 | cut -d= -f2)
[ -z "$AID" ] && AID=9a6095d7a0c1431aa968c9443e17d71b
echo "cookie items=$N len=${#C} appId=$AID"
am broadcast -a io.github.mangi.balbar.PUSH -p com.android.systemui \
  --es api_cookie "$C" --ez api_on true --es api_appid "$AID" >/dev/null 2>&1
echo "injected"
