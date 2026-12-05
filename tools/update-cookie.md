# 更新联通 Cookie（抓到最新 Cookie 注入 balbar）

前提：设备已 root；balbar 已装；SystemUI 侧接口拉取正常。

## 一键流程（Eta 执行，用户只需说“更新话费 Cookie”）
1. Linux 侧起 MITM：`sh tools/抓cookie.sh start`
2. Android 侧装 CA + 代理：
   ```
   DST=/data/local/tmp/mitm_ca; SRC=/apex/com.android.conscrypt/cacerts
   rm -rf $DST; mkdir -p $DST; cp $SRC/* $DST/; cp /data/local/tmp/eta/项目/unicom_api/mitm/ca.crt $DST/4a360832.0
   chmod 644 $DST/*; chcon u:object_r:system_file:s0 $DST/*; mount --bind $DST $SRC
   settings put global http_proxy 127.0.0.1:8899
   am force-stop com.sinovatech.unicom.ui; monkey -p com.sinovatech.unicom.ui -c android.intent.category.LAUNCHER 1
   sleep 15
   ```
3. 取最新 Cookie：
   ```
   `node –e` 从 /workspace/项目/unicom_api/mitm/capture.log 里找 host=m.client.10010.com 的 reqHeaders.cookie
   ```
4. 注入（SystemUI 会立即写 prefs 并同步一次）：
   ```
   am broadcast -a io.github.mangi.balbar.PUSH -p com.android.systemui --es api_cookie "$C" --ez api_on true --es api_appid <设备码>
   ```
5. 收尾：`settings delete global http_proxy; umount /apex/com.android.conscrypt/cacerts; sh tools/抓cookie.sh stop`

## 验证
SystemUI prefs `/data/user_de/0/com.android.systemui/shared_prefs/balbar.xml`：
api_msg = “话费 X ｜ 流量 Y” 即成功；日志 `[BalBar] rewrite -> [联通 本月剩余：… ｜ 话费…]`。
