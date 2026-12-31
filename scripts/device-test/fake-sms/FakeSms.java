package fr.selrak.fakesms;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Person;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;
import android.telephony.SmsMessage;

/** Shows a received SMS the way a messages app does: one notification a sender, titled by its number. */
public class FakeSms extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("sms", "SMS", NotificationManager.IMPORTANCE_HIGH));
        for (SmsMessage m : Telephony.Sms.Intents.getMessagesFromIntent(i)) {
            String from = m.getOriginatingAddress();
            Person sender = new Person.Builder().setName(from).setUri("tel:" + from).build();
            nm.notify(from, 1, new Notification.Builder(c, "sms").setSmallIcon(android.R.drawable.stat_notify_chat)
                .setCategory(Notification.CATEGORY_MESSAGE).setShortcutId(from)
                .setStyle(new Notification.MessagingStyle(new Person.Builder().setName("Moi").build())
                    .addMessage(m.getMessageBody(), System.currentTimeMillis(), sender)).build());
        }
    }
}

class Unused extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {}
}
