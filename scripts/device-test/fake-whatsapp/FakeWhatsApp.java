package com.whatsapp;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Person;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.telecom.PhoneAccount;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;

/**
 * Publishes what WhatsApp publishes, as seen on the S25 on 31/12/2026 (docs/JOURNAL_ESSAIS.md):
 * message; ring (active account: a call Android announces without a number, plus a notification);
 * inactive (other account: a notification only); end.
 */
public class FakeWhatsApp extends BroadcastReceiver {
    private static final String CHANNEL = "fake";
    static final int CALL_ID = 23;

    @Override public void onReceive(Context c, Intent i) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Fake", NotificationManager.IMPORTANCE_HIGH));
        String who = i.getStringExtra("who");
        String id = i.getStringExtra("id");
        switch (String.valueOf(i.getAction())) {
            case "message": {
                Person sender = new Person.Builder().setName(who).setKey(id + "@lid").build();
                // "at": when the message was sent; "count": how many the notification shows, that one last.
                long at = i.hasExtra("at") ? Long.parseLong(i.getStringExtra("at")) : System.currentTimeMillis();
                int count = i.hasExtra("count") ? Integer.parseInt(i.getStringExtra("count")) : 1;
                Notification.MessagingStyle style = new Notification.MessagingStyle(new Person.Builder().setName("Moi").build());
                String group = i.getStringExtra("group");
                if (group != null) style.setConversationTitle(group).setGroupConversation(true);
                for (int n = count - 1; n >= 0; n--) style.addMessage("Bonjour", at - n, sender);
                nm.notify(id + "@lid", 1, builder(c).setCategory(Notification.CATEGORY_MESSAGE).setShortcutId(id + "@lid")
                    .setStyle(style).build());
                break;
            }
            case "inactive":
                nm.notify(id + "ringing_call0000", 64, builder(c).setCategory(Notification.CATEGORY_CALL).setOngoing(true)
                    .setContentTitle("[ +49 151 00000000 ]").setContentText(i.getStringExtra("text")).build());
                break;
            case "ring": {
                TelecomManager telecom = c.getSystemService(TelecomManager.class);
                PhoneAccountHandle handle = new PhoneAccountHandle(new ComponentName(c, FakeCalls.class), "fake");
                telecom.registerPhoneAccount(PhoneAccount.builder(handle, "Fake")
                    .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED).addSupportedUriScheme("sip").build());
                Bundle extras = new Bundle();
                extras.putParcelable(TelecomManager.EXTRA_INCOMING_CALL_ADDRESS, Uri.fromParts("sip", "x", null));
                telecom.addNewIncomingCall(handle, extras);
                // Without a caller: as if WhatsApp's notifications were blocked.
                if (who != null) {
                    Bundle call = new Bundle();
                    call.putInt("android.callType", 1);
                    call.putBoolean("isGroupCall", i.hasExtra("group")); // Supposed: no group call was seen yet.
                    nm.notify(CALL_ID, builder(c).setCategory(Notification.CATEGORY_CALL).setOngoing(true)
                        .setContentTitle(who).setContentText("Appel vocal entrant").addExtras(call).build());
                }
                break;
            }
            case "unnotify": // WhatsApp removes its notification just before Android's own signal.
                nm.cancel(CALL_ID);
                break;
            case "end":
                if (id != null) nm.cancel(id + "ringing_call0000", 64);
                else { nm.cancel(CALL_ID); FakeCalls.end(); }
                break;
            case "read":
                nm.cancel(id + "@lid", 1);
                break;
        }
    }

    private static Notification.Builder builder(Context c) {
        return new Notification.Builder(c, CHANNEL).setSmallIcon(android.R.drawable.stat_notify_chat).setAutoCancel(true);
    }
}
