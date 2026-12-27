package com.usbmodem;
import android.content.*; import java.text.SimpleDateFormat; import java.util.*;
class Stats {
  static SharedPreferences p(Context c){ return c.getSharedPreferences("stats",0); }
  static synchronized void add(Context c,long rx,long tx){ SharedPreferences s=p(c); long now=System.currentTimeMillis(); SharedPreferences.Editor e=s.edit(); if(s.getLong("since",0)==0) e.putLong("since",now);
    e.putLong("rx",s.getLong("rx",0)+rx).putLong("tx",s.getLong("tx",0)+tx).putLong("until",now).apply(); }
  static synchronized void clear(Context c){ long now=System.currentTimeMillis(); p(c).edit().clear().putLong("since",now).putLong("until",now).apply(); }
  static String size(long b){ if(b<1000000) return String.format(Locale.forLanguageTag("ru"),"%d КБ",(b+999)/1000); if(b<1000000000L) return String.format(Locale.forLanguageTag("ru"),"%.1f МБ",b/1e6); return String.format(Locale.forLanguageTag("ru"),"%.2f ГБ",b/1e9); }
  static String date(long t){ return new SimpleDateFormat("dd.MM.yyyy HH:mm",Locale.ROOT).format(new Date(t)); }
}
