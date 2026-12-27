package com.usbmodem;
import android.app.*; import android.content.*; import android.content.pm.ServiceInfo; import android.hardware.usb.*; import android.os.*; import android.util.Log;
import java.io.*; import java.nio.file.*;
public class ModemService extends Service {
  static final String STOP="stop"; static volatile String state="Выключен"; static volatile boolean on,up; // on = user wants it running
  private java.lang.Process proc; private Thread worker; private boolean fg;
  static void start(Context c){ c.startForegroundService(new Intent(c,ModemService.class)); }
  static void stop(Context c){ if(on) c.startService(new Intent(c,ModemService.class).setAction(STOP)); }
  @Override public IBinder onBind(Intent i){ return null; }
  @Override public int onStartCommand(Intent i,int f,int id){
    if(i!=null&&STOP.equals(i.getAction())){ on=false; set("Выключаю…"); closeRoot(); if(worker==null) end("Выключен"); return START_NOT_STICKY; }
    foreground(); if(worker==null){ on=true; worker=new Thread(this::run); worker.start(); } else on=true; return START_NOT_STICKY; }
  private void foreground(){ NotificationManager n=getSystemService(NotificationManager.class); n.createNotificationChannel(new NotificationChannel("m","Модем",NotificationManager.IMPORTANCE_LOW)); startForeground(1,note(),ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE); fg=true; }
  private Notification note(){ PendingIntent o=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE), s=PendingIntent.getService(this,1,new Intent(this,ModemService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE);
    return new Notification.Builder(this,"m").setSmallIcon(R.drawable.ic_stat).setContentTitle("USB-модем").setContentText(state).setContentIntent(o).setOngoing(true).setShowWhen(false).addAction(new Notification.Action.Builder(null,"Выключить",s).build()).build(); }
  private void set(String s){ if(s.equals(state)) return; state=s; if(fg) getSystemService(NotificationManager.class).notify(1,note()); }
  private synchronized void closeRoot(){ if(proc!=null) try { proc.getOutputStream().close(); } catch(IOException e){} } // stdin EOF stops the root side cleanly
  private boolean plugged(){ for(UsbDevice d:getSystemService(UsbManager.class).getDeviceList().values()) if(d.getVendorId()==1478) return true; return false; }
  private void run(){ String last="Выключен"; int again=0;
    while(on){ long t=SystemClock.elapsedRealtime(); String e=once(); up=false; last="Выключен"; if(!on) break;
      if(e.startsWith("gone")){ last="Модем вынут"; if(SystemClock.elapsedRealtime()-t>60000) again=0; SystemClock.sleep(4000); if(on&&plugged()&&again++<3) continue; } // the modem restarts itself after deep sleep
      else last=e.startsWith("error ")?e.substring(6):"Остановлен: "+e; break; }
    final String l=last; new Handler(Looper.getMainLooper()).post(()->{ worker=null; if(on&&l.equals("Модем вынут")&&plugged()){ worker=new Thread(this::run); worker.start(); } else { on=false; end(l); } }); }
  private void end(String s){ state=s; fg=false; stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); }
  private String once(){ String end=null; try { set("Запускаю…"); File x=new File(getFilesDir(),"tapexec"); try(InputStream in=getAssets().open("tapexec")){ Files.copy(in,x.toPath(),StandardCopyOption.REPLACE_EXISTING); } x.setExecutable(true);
      java.lang.Process p=new ProcessBuilder("su","-c","export CLASSPATH="+getPackageCodePath()+"; exec "+x+" /system/bin/app_process /system/bin --nice-name=usbmodem_root com.usbmodem.Root "+getFilesDir()).redirectErrorStream(true).start();
      synchronized(this){ proc=p; } if(!on) closeRoot();
      try(BufferedReader r=new BufferedReader(new InputStreamReader(p.getInputStream()))){ String s; boolean any=false; while((s=r.readLine())!=null){
        if(s.startsWith("T ")){ String[] v=s.split(" "); Stats.add(this,Long.parseLong(v[1]),Long.parseLong(v[2])); continue; }
        Log.i("UsbModem",s); any=true;
        if(s.startsWith("S ")){ up=false; if(on) set(s.substring(2)); } else if(s.startsWith("UP")){ up=true; String o=s.substring(2).trim(); if(on) set("Интернет включён"+(o.isEmpty()?"":" ("+o+")")); } else if(s.startsWith("END ")) end=s.substring(4); }
        int rc=p.waitFor(); if(end==null) end="error "+(any?"Программа остановилась ("+rc+")":"Нет root-доступа: разреши его в Magisk"); }
    } catch(Exception e){ Log.e("UsbModem","run",e); end="error Нет root-доступа: разреши его в Magisk"; }
    synchronized(this){ proc=null; } return end; }
  @Override public void onDestroy(){ on=false; closeRoot(); super.onDestroy(); }
}
