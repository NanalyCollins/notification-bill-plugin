package io.github.collins.balbar;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.telephony.SmsMessage;

/** 收到运营商短信（余额 / 剩余流量）就更新并推送给 SystemUI。 */
public final class SmsReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (true) return;   // 短信来源已停用：不再从短信更新话费/流量
        try {
            if (intent == null) return;
            Object[] pdus = (Object[]) intent.getExtras().get("pdus");
            if (pdus == null) return;
            String format = intent.getStringExtra("format");
            StringBuilder sb = new StringBuilder();
            String address = null;
            for (Object pdu : pdus) {
                SmsMessage msg = format != null
                        ? SmsMessage.createFromPdu((byte[]) pdu, format)
                        : SmsMessage.createFromPdu((byte[]) pdu);
                if (msg == null) continue;
                if (address == null) address = msg.getOriginatingAddress();
                sb.append(msg.getMessageBody());
            }
            String body = sb.toString();
            boolean carrier = BalanceParser.looksLikeCarrier(address);
            if (!carrier && !body.contains("余额") && !body.contains("剩余流量")) return;

            String balance = BalanceParser.parse(body);
            String remain = BalanceParser.parseRemain(body);
            if (balance == null && remain == null) return;

            SharedPreferences sp = context.getSharedPreferences(Common.PREFS, Context.MODE_PRIVATE);
            SharedPreferences.Editor e = sp.edit();
            if (balance != null) e.putString(Common.KEY_BALANCE, balance);
            if (remain != null) e.putString(Common.KEY_REMAIN, remain);
            if (balance != null) e.putBoolean(Common.KEY_ENABLED, true);
            e.apply();

            Intent push = new Intent(Common.ACTION_PUSH)
                    .setPackage(Common.SYSTEMUI)
                    .putExtra(Common.EXTRA_BALANCE, sp.getString(Common.KEY_BALANCE, ""))
                    .putExtra(Common.EXTRA_REMAIN, sp.getString(Common.KEY_REMAIN, ""))
                    .putExtra(Common.EXTRA_PREFIX, sp.getString(Common.KEY_PREFIX, Common.DEFAULT_PREFIX))
                    .putExtra(Common.EXTRA_SUFFIX, sp.getString(Common.KEY_SUFFIX, Common.DEFAULT_SUFFIX))
                    .putExtra(Common.EXTRA_ENABLED, sp.getBoolean(Common.KEY_ENABLED, true));
            context.sendBroadcast(push);
        } catch (Throwable ignored) {
        }
    }
}