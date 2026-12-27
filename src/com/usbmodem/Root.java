package com.usbmodem;
import android.content.Context; import android.net.*; import android.os.*;
import java.io.*; import java.lang.reflect.*; import java.net.*; import java.nio.ByteBuffer; import java.util.*;
/**
 * Root side, started by ModemService as: su -> tapexec -> app_process com.usbmodem.Root <files dir>.
 * fd 9 = TAP wwan0. stdin EOF = stop. stdout lines: "S text" state, "UP operator", "T rx tx" traffic since the last T, "L text" log, "END code text".
 */
public class Root {
  static final PrintStream O=new PrintStream(new FileOutputStream(FileDescriptor.out),true);
  static final Object lock=new Object(); static volatile boolean stop,gone,lost; static volatile long rx,tx; static long rxS,txS;
  static Context ctx; static Handler h; static NetworkAgent agent; static Qmi q; static byte[] handle; static boolean pumping; static File marker;
  static final byte[] mac=new byte[6]; static final int IF=3, N=16;
  static void say(String s){ synchronized(O){ O.println(s); } }
  static void wake(){ synchronized(lock){ lock.notifyAll(); } }
  static void nap(long ms) throws Exception { synchronized(lock){ if(!stop&&!gone) lock.wait(ms); } }
  static String sh(String c){ try { java.lang.Process p=new ProcessBuilder("/system/bin/sh","-c",c+" </dev/null").redirectErrorStream(true).start(); String s=new String(p.getInputStream().readAllBytes()).trim(); p.waitFor(); return s; } catch(Exception e){ return ""+e; } }

  public static void main(String[] a){
    marker=new File(a[0],"datasaver_by_modem");
    Thread in=new Thread(()->{ try { while(System.in.read()>=0){} } catch(IOException e){} stop=true; wake(); }); in.setDaemon(true); in.start();
    String end="stopped";
    try { if(Looper.getMainLooper()==null) Looper.prepareMainLooper();
      Class<?> at=Class.forName("android.app.ActivityThread"); Object t=at.getMethod("systemMain").invoke(null); ctx=(Context)at.getMethod("getSystemContext").invoke(t);
      Field sy=at.getDeclaredField("mSystemThread"); sy.setAccessible(true); sy.setBoolean(t,false); // UsbDevice refuses to unparcel in a "system" process
      HandlerThread ht=new HandlerThread("net"); ht.start(); h=new Handler(ht.getLooper());
      end=work();
    } catch(Throwable e){ Throwable x=e; while(x.getCause()!=null) x=x.getCause(); StackTraceElement[] st=x.getStackTrace(); say("L "+x+(st.length>0?" at "+st[0]:"")); end="error Сбой программы"; }
    finish(); say("END "+(gone?"gone":end)); Runtime.getRuntime().halt(0); }

  static void finish(){ dropNet(); traffic(); try { if(!gone&&q!=null){ if(handle!=null) q.req(1,0x21,4000,Qmi.tlv(1,handle)); q.release(); } } catch(Throwable e){}
    if(marker.exists()){ sh("cmd netpolicy set restrict-background false"); marker.delete(); } }
  static void traffic(){ long r=rx,t=tx; if(r!=rxS||t!=txS){ say("T "+(r-rxS)+" "+(t-txS)); rxS=r; txS=t; } }
  static void dropNet(){ if(agent!=null){ try { agent.unregister(); } catch(Throwable e){} agent=null; } }

  static String work() throws Exception {
    String id=null; for(int i=0;i<20&&!stop&&(id=Usb.find())==null;i++) nap(500);
    if(stop) return "stopped"; if(id==null) return "error Модем не найден";
    bindApp();
    if(id.equals("98ff")){ say("S Переключаю модем…"); Usb.open(); Usb.ctl(0x40,0x0B,1,0,new byte[0],0,1000); Usb.close(); // SierraMode, see usb-modeswitch-data 05c6:98ff
      id=null; for(int i=0;i<80&&!stop;i++){ nap(250); id=Usb.find(); if("6001".equals(id)) break; }
      if(stop) return "stopped"; if(!"6001".equals(id)) return "error Модем не переключился"; nap(1000); bindApp(); }
    if(!Usb.open()||!Usb.claim(2)||!Usb.claim(IF)) return "error Нет доступа к модему";
    String[] m=Usb.rd("/sys/class/net/wwan0/address").split(":"); for(int j=0;j<6;j++) mac[j]=(byte)Integer.parseInt(m[j],16);
    int fails=0;
    while(!stop&&!gone){ lost=false;
      String e=register(); if(e!=null) return stop?"stopped":"error "+e;
      e=session(); if(e!=null){ if(stop||gone) break; say("L "+e); if(++fails>=4) return "error Сеть не дала интернет"; say("S Пробую ещё раз…"); nap(5000); continue; }
      fails=0; if(!pumping){ pumping=true; pump(); }
      int tick=0; while(!stop&&!gone&&!lost){ nap(10000); if(stop||gone) break; traffic();
        if(++tick%3==0){ TreeMap<Integer,byte[]> r=q.req(1,0x22,3000); if(Usb.find()==null){ gone=true; break; } if(Qmi.ok(r)&&r.containsKey(1)&&r.get(1)[0]!=2) lost=true; } }
      if(lost){ say("S Связь пропала, подключаюсь снова…"); dropNet(); handle=null; } }
    return "stopped"; }

  /** Waits until the SIM is ready and the modem is registered. Returns an error or null. */
  static String register() throws Exception { say("S Ищу сеть…"); Usb.at("ATE0",1500); String sim="";
    for(int i=0;i<90&&!stop&&!gone;i++){ if(Usb.find()==null){ gone=true; break; }
      if(!sim.contains("READY")){ sim=Usb.at("AT+CPIN?",1500); if(sim.contains("SIM PIN")||sim.contains("SIM PUK")) return "На симке включён PIN-код"; }
      if(sim.contains("READY")) for(String c:new String[]{"AT+CEREG?","AT+CREG?"}){ String r=Usb.at(c,1500).replaceAll("\\s",""); if(r.matches(".*REG:\\d,[15](\\D.*)?")) return null; }
      nap(1000); }
    return sim.contains("READY")?"Нет сети":"Симка не читается"; }

  static String ip(TreeMap<Integer,byte[]> s,int t){ byte[] b=s.get(t); return b==null||b.length<4?null:(b[3]&255)+"."+(b[2]&255)+"."+(b[1]&255)+"."+(b[0]&255); }
  static String session() throws Exception { say("S Подключаю интернет…");
    if(q==null){ Usb.ctl(0x21,0x22,1,IF,new byte[0],0,500); q=new Qmi(IF); q.verbose=false; q.req(0,0x27,3000); if(!q.client(1)){ q=null; return "no WDS client"; } }
    TreeMap<Integer,byte[]> r=q.req(1,0x20,30000,Qmi.tlv(0x19,new byte[]{4})); if(!Qmi.ok(r)) return "start network failed "+(r==null?"":dump(r));
    handle=r.get(1); TreeMap<Integer,byte[]> s=q.req(1,0x2D,3000,Qmi.tlv(0x10,new byte[]{0x10,(byte)0xE3,0,0})); if(!Qmi.ok(s)) return "no settings";
    String addr=ip(s,0x1e), gw=ip(s,0x20), d1=ip(s,0x15), d2=ip(s,0x16); if(addr==null||gw==null) return "no address"; int p=0; byte[] mk=s.get(0x21); if(mk!=null) for(byte x:mk) p+=Integer.bitCount(x&255); else p=30;
    int mtu=s.containsKey(0x29)?Qmi.u16(s.get(0x29),0):1500;
    String o=sh("echo 1 > /proc/sys/net/ipv6/conf/wwan0/disable_ipv6; ip addr flush dev wwan0; ip link set wwan0 mtu "+mtu+" up && ip addr add "+addr+"/"+p+" dev wwan0"); if(!o.isEmpty()) say("L ip: "+o);
    // Limited SIM: background traffic of apps is blocked while the modem is on (Data Saver acts on metered networks only).
    if(sh("cmd netpolicy get restrict-background").contains("disabled")){ marker.createNewFile(); sh("cmd netpolicy set restrict-background true"); }
    announce(addr,p,gw,d1,d2,mtu);
    String op=Usb.at("AT+COPS?",2000); int i=op.indexOf('"'), j=op.indexOf('"',i+1); say("UP "+(i>=0&&j>i?op.substring(i+1,j):"")); return null; }
  static String dump(TreeMap<Integer,byte[]> r){ StringBuilder s=new StringBuilder(); for(Map.Entry<Integer,byte[]> e:r.entrySet()) s.append(String.format(" %02x=%s",e.getKey(),Qmi.hex(e.getValue()))); return s.toString(); }

  /** Registers wwan0 in Android as a metered network. */
  static void announce(String addr,int p,String gw,String d1,String d2,int mtu) throws Exception {
    Class<?> B=Class.forName("android.net.NetworkCapabilities$Builder"); Object b=B.getConstructor().newInstance();
    B.getMethod("addTransportType",int.class).invoke(b,NetworkCapabilities.TRANSPORT_ETHERNET); B.getMethod("removeCapability",int.class).invoke(b,NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
    for(String n:new String[]{"INTERNET","NOT_RESTRICTED","TRUSTED","NOT_VPN","NOT_ROAMING","NOT_CONGESTED","NOT_SUSPENDED","NOT_VCN_MANAGED","NOT_BANDWIDTH_CONSTRAINED"})
      try { B.getMethod("addCapability",int.class).invoke(b,NetworkCapabilities.class.getField("NET_CAPABILITY_"+n).getInt(null)); } catch(NoSuchFieldException e){ say("L no capability "+n); }
    NetworkCapabilities nc=(NetworkCapabilities)B.getMethod("build").invoke(b);
    LinkProperties lp=new LinkProperties(); lp.setInterfaceName("wwan0"); lp.setMtu(mtu); InetAddress g=InetAddress.getByName(gw);
    Constructor<?> la=LinkAddress.class.getDeclaredConstructor(InetAddress.class,int.class); la.setAccessible(true); lp.setLinkAddresses(Collections.singletonList((LinkAddress)la.newInstance(InetAddress.getByName(addr),p)));
    List<InetAddress> dns=new ArrayList<>(); for(String d:new String[]{d1,d2}) if(d!=null&&!d.equals("0.0.0.0")) dns.add(InetAddress.getByName(d)); lp.setDnsServers(dns);
    Constructor<?> ri=RouteInfo.class.getDeclaredConstructor(IpPrefix.class,InetAddress.class,String.class); ri.setAccessible(true); lp.addRoute((RouteInfo)ri.newInstance(new IpPrefix(InetAddress.getByName("0.0.0.0"),0),g,"wwan0"));
    NetworkScore sc=new NetworkScore.Builder().setLegacyInt(70).setKeepConnectedReason(2).build(); // 2 = KEEP_CONNECTED_FOR_TEST: stay up while Wi-Fi is preferred
    agent=new NetworkAgent(ctx,h.getLooper(),"UsbModem",nc,lp,sc,new NetworkAgentConfig.Builder().setLegacyType(9).setLegacyTypeName("ETHERNET").build(),null){
      @Override public void onNetworkUnwanted(){ say("L network unwanted"); if(!stop){ lost=true; wake(); } }
      @Override public void onValidationStatus(int s,Uri u){ say("L validation "+s); } };
    agent.register(); agent.markConnected(); }

  /** Makes this app the default for the modem, so Android shows no "open with" question. */
  static void bindApp(){ try { android.hardware.usb.UsbManager um=(android.hardware.usb.UsbManager)ctx.getSystemService(Context.USB_SERVICE); Object s=Class.forName("android.hardware.usb.IUsbManager$Stub").getMethod("asInterface",IBinder.class).invoke(null,Class.forName("android.os.ServiceManager").getMethod("getService",String.class).invoke(null,"usb"));
      for(android.hardware.usb.UsbDevice d:um.getDeviceList().values()) if(d.getVendorId()==0x05c6) Class.forName("android.hardware.usb.IUsbManager").getMethod("setDevicePackage",android.hardware.usb.UsbDevice.class,String.class,int.class).invoke(s,d,"com.usbmodem",0);
    } catch(Throwable e){ Throwable x=e.getCause()!=null?e.getCause():e; StringBuilder t=new StringBuilder(); for(StackTraceElement y:x.getStackTrace()) if(t.length()<500) t.append(" < ").append(y); say("L bind "+x+t); } }

  static void pump() throws Exception {
    FileDescriptor fd=new FileDescriptor(); Method sf=FileDescriptor.class.getDeclaredMethod("setInt$",int.class); sf.setAccessible(true); sf.invoke(fd,9);
    FileInputStream in=new FileInputStream(fd); FileOutputStream out=new FileOutputStream(fd); final Object[] rq=new Object[N]; final ByteBuffer[] bb=new ByteBuffer[N];
    for(int j=0;j<N;j++){ rq[j]=Usb.request(0x86); bb[j]=ByteBuffer.allocateDirect(2048); }
    Thread up=new Thread(()->{ byte[] b=new byte[4096]; int err=0; try { while(!stop&&!gone){ int n=in.read(b,0,2048); if(n<=0) continue; int m=n%512==0?n+1:n; // avoid a missing zero-length packet
          if(Usb.bulk(0x04,b,m,2000)<0){ if(Usb.find()==null){ gone=true; wake(); } else if(++err>50) { lost=true; err=0; wake(); } } else { err=0; tx+=Math.max(0,n-14); } } } catch(Throwable e){ say("L up "+e); } });
    Thread dn=new Thread(()->{ byte[] b=new byte[2048], f=new byte[2062]; System.arraycopy(mac,0,f,0,6); f[6]=2; f[12]=8; f[13]=0; int err=0; try {
        for(int j=0;j<N;j++) Usb.queue.invoke(rq[j],bb[j],0,2048);
        while(!stop&&!gone){ Object x; try { x=Usb.wait.invoke(Usb.c,30000L); } catch(InvocationTargetException e){ if(e.getCause() instanceof java.util.concurrent.TimeoutException) continue; throw e; }
          int j=0; while(j<N&&rq[j]!=x) j++; int n=-1; if(j<N) n=(Integer)Usb.deq.invoke(x);
          if(n<0){ if(Usb.find()==null||++err>40){ gone=true; wake(); break; } Thread.sleep(50); if(j==N) continue; } else err=0;
          if(n>=14){ bb[j].clear(); bb[j].get(b,0,n); }
          bb[j].clear(); if(!(Boolean)Usb.queue.invoke(x,bb[j],0,2048)){ gone=true; wake(); }
          if(n<14) continue;
          if((b[0]&0xF0)==0x40){ System.arraycopy(b,0,f,14,n); out.write(f,0,n+14); rx+=n; } // this modem sometimes omits the Ethernet header
          else { if((b[0]&1)==0) System.arraycopy(mac,0,b,0,6); out.write(b,0,n); rx+=n-14; } } } catch(Throwable e){ say("L down "+e+" "+e.getCause()); gone=Usb.find()==null; lost=true; wake(); } });
    up.setDaemon(true); dn.setDaemon(true); up.start(); dn.start(); }
}
