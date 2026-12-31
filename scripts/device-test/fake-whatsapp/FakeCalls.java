package com.whatsapp;

import android.telecom.Connection;
import android.telecom.ConnectionRequest;
import android.telecom.ConnectionService;
import android.telecom.DisconnectCause;
import android.telecom.PhoneAccountHandle;

/** An incoming call managed by the app itself, like WhatsApp's. */
public class FakeCalls extends ConnectionService {
    private static Connection current;

    @Override public Connection onCreateIncomingConnection(PhoneAccountHandle account, ConnectionRequest request) {
        current = new Connection() {
            @Override public void onReject() { FakeCalls.end(); }
            @Override public void onDisconnect() { FakeCalls.end(); }
        };
        current.setConnectionProperties(Connection.PROPERTY_SELF_MANAGED);
        current.setAudioModeIsVoip(true);
        current.setRinging();
        return current;
    }

    static void end() {
        if (current == null) return;
        current.setDisconnected(new DisconnectCause(DisconnectCause.MISSED));
        current.destroy();
        current = null;
    }
}
