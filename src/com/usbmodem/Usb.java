package com.usbmodem;
import java.io.*; import java.lang.reflect.*; import java.nio.ByteBuffer; import java.nio.file.*; import android.os.ParcelFileDescriptor;
/** usbfs access to the modem. Runs only in the root process. */
class Usb {
  static final Class<?> I=int.class; static Class<?> k; static Object c; static String dev;
  static Method init,queue,wait,deq;
  static String rd(String p){ try { return new String(Files.readAllBytes(Paths.get(p))).trim(); } catch(Exception e){ return ""; } }
  /** Product id of the plugged modem ("98ff"/"6001") or null; sets dev. */
  static String find(){ File[] l=new File("/sys/bus/usb/devices").listFiles(); if(l!=null) for(File f:l){ String p=f.getPath(); if(!rd(p+"/idVendor").equals("05c6")) continue;
      String id=rd(p+"/idProduct"); if(id.equals("98ff")||id.equals("6001")){ dev=f.getName(); return id; } } return null; }
  static Object call(String n,Class<?>[] t,Object... a) throws Exception { Method m=k.getDeclaredMethod(n,t); m.setAccessible(true); return m.invoke(c,a); }
  static boolean open() throws Exception { String p="/sys/bus/usb/devices/"+dev; String n=String.format("/dev/bus/usb/%03d/%03d",Integer.parseInt(rd(p+"/busnum")),Integer.parseInt(rd(p+"/devnum")));
    k=Class.forName("android.hardware.usb.UsbDeviceConnection"); Constructor<?> q=k.getDeclaredConstructor(Class.forName("android.hardware.usb.UsbDevice")); q.setAccessible(true); c=q.newInstance((Object)null);
    try(ParcelFileDescriptor f=ParcelFileDescriptor.open(new File(n),ParcelFileDescriptor.MODE_READ_WRITE)){ return (Boolean)call("native_open",new Class<?>[]{String.class,FileDescriptor.class},n,f.getFileDescriptor()); } }
  static void close(){ try { call("native_close",new Class<?>[0]); } catch(Exception e){} }
  static boolean claim(int i) throws Exception { return (Boolean)call("native_claim_interface",new Class<?>[]{I,boolean.class},i,true); }
  static int ctl(int rt,int rq,int v,int i,byte[] b,int len,int to) throws Exception { return (Integer)call("native_control_request",new Class<?>[]{I,I,I,I,byte[].class,I,I,I},rt,rq,v,i,b,0,len,to); }
  static Method bulkM;
  static int bulk(int ep,byte[] b,int len,int to) throws Exception { if(bulkM==null){ bulkM=k.getDeclaredMethod("native_bulk_request",I,byte[].class,I,I,I); bulkM.setAccessible(true); } return (Integer)bulkM.invoke(c,ep,b,0,len,to); }
  /** One AT command on the port of interface 2. */
  static String at(String cmd,int ms) throws Exception { byte[] w=(cmd+"\r").getBytes(), b=new byte[2048]; if(bulk(0x03,w,w.length,1000)<0) return "";
    StringBuilder s=new StringBuilder(); long end=System.currentTimeMillis()+ms; while(System.currentTimeMillis()<end){ int n=bulk(0x84,b,b.length,300); if(n>0){ s.append(new String(b,0,n,"ISO-8859-1")); if(s.indexOf("\r\nOK\r\n")>=0||s.indexOf("ERROR")>=0) break; } } return s.toString(); }
  // Asynchronous reads: a blocking USBDEVFS_BULK without timeout cannot be interrupted and leaves the process stuck in the kernel.
  static Object request(int ep) throws Exception { Class<?> R=Class.forName("android.hardware.usb.UsbRequest");
    if(init==null){ init=R.getDeclaredMethod("native_init",k,I,I,I,I); queue=R.getDeclaredMethod("native_queue",ByteBuffer.class,I,I); deq=R.getDeclaredMethod("native_dequeue_direct"); wait=k.getDeclaredMethod("native_request_wait",long.class);
      for(Method m:new Method[]{init,queue,wait,deq}) m.setAccessible(true); }
    Object r=R.getDeclaredConstructor().newInstance(); if(!(Boolean)init.invoke(r,c,ep,2,512,0)) throw new IOException("urb init"); return r; }
}
