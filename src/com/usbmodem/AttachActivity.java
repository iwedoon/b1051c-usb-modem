package com.usbmodem;
import android.app.Activity; import android.os.Bundle;
/** Started by Android itself when the modem is plugged in. Shows nothing, only starts the service. */
public class AttachActivity extends Activity { @Override protected void onCreate(Bundle b){ super.onCreate(b); ModemService.start(this); finish(); } }
