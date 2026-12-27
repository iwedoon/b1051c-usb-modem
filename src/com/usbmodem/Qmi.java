package com.usbmodem;
import java.util.*;
/** Minimal QMI client over usbfs control transfers. */
class Qmi {
  final int ifn; int tid=1; final Map<Integer,Integer> cid=new HashMap<>(); boolean verbose=true;
  Qmi(int ifn){ this.ifn=ifn; }
  static byte[] tlv(int t, byte[] v){ byte[] r=new byte[3+v.length]; r[0]=(byte)t; r[1]=(byte)v.length; r[2]=(byte)(v.length>>8); System.arraycopy(v,0,r,3,v.length); return r; }
  static byte[] cat(byte[]... p){ int n=0; for(byte[] x:p)n+=x.length; byte[] r=new byte[n]; n=0; for(byte[] x:p){System.arraycopy(x,0,r,n,x.length);n+=x.length;} return r; }
  static int u16(byte[] b,int o){ return (b[o]&255)|((b[o+1]&255)<<8); }
  static String hex(byte[] b){ StringBuilder s=new StringBuilder(); for(byte x:b)s.append(String.format("%02x",x)); return s.toString(); }
  /** Sends a request, returns TLVs of the matching response or null. */
  synchronized TreeMap<Integer,byte[]> req(int svc,int msg,int timeoutMs,byte[]... tlvs) throws Exception {
    byte[] body=cat(tlvs); int t=tid=(tid%200)+1; int h=svc==0?6:7; byte[] m=new byte[6+h+body.length]; int len=m.length-1;
    m[0]=1; m[1]=(byte)len; m[2]=(byte)(len>>8); m[4]=(byte)svc; m[5]=(byte)(svc==0?0:cid.get(svc)); int o=6; m[o++]=0; m[o++]=(byte)t; if(svc!=0)m[o++]=0;
    m[o++]=(byte)msg; m[o++]=(byte)(msg>>8); m[o++]=(byte)body.length; m[o++]=(byte)(body.length>>8); System.arraycopy(body,0,m,o,body.length);
    int w=Usb.ctl(0x21,0,0,ifn,m,m.length,1000); if(w<0){ System.out.println("qmi send failed svc "+svc+" msg "+Integer.toHexString(msg)); return null; }
    long end=System.currentTimeMillis()+timeoutMs; byte[] b=new byte[4096];
    while(System.currentTimeMillis()<end){ int n=Usb.ctl(0xA1,1,0,ifn,b,b.length,500);
      if(n<12||b[0]!=1){ Thread.sleep(20); continue; }
      int s=b[4]&255, rh=s==0?6:7, rt=s==0?b[7]&255:u16(b,7), rm=u16(b,6+rh-4);
      if(s!=svc||rt!=t||rm!=msg||(b[6]&(s==0?1:2))==0) continue;
      TreeMap<Integer,byte[]> r=new TreeMap<>(); int p=6+rh; while(p+3<=n){ int l=u16(b,p+1); if(p+3+l>n)break; r.put(b[p]&255,Arrays.copyOfRange(b,p+3,p+3+l)); p+=3+l; }
      if(verbose){ StringBuilder q=new StringBuilder(); for(Map.Entry<Integer,byte[]> e:r.entrySet())q.append(String.format(" %02x=%s",e.getKey(),hex(e.getValue()))); System.out.println(String.format("svc %02x msg %04x:%s",svc,msg,q)); }
      return r; }
    System.out.println(String.format("svc %02x msg %04x: no answer",svc,msg)); return null; }
  static boolean ok(TreeMap<Integer,byte[]> r){ return r!=null && r.containsKey(2) && u16(r.get(2),0)==0; }
  boolean client(int svc) throws Exception { TreeMap<Integer,byte[]> r=req(0,0x22,3000,tlv(1,new byte[]{(byte)svc})); if(!ok(r))return false; cid.put(svc,r.get(1)[1]&255); return true; }
  void release() throws Exception { for(Map.Entry<Integer,Integer> e:cid.entrySet()) req(0,0x23,1000,tlv(1,new byte[]{(byte)(int)e.getKey(),(byte)(int)e.getValue()})); cid.clear(); }
}
