package com.usbmodem;
import android.app.*; import android.content.*; import android.graphics.*; import android.graphics.drawable.GradientDrawable; import android.os.*; import android.view.*; import android.widget.*;
public class MainActivity extends Activity {
  private TextView state,total,parts,period; private Button power; private final Handler h=new Handler(Looper.getMainLooper()); private float d;
  private final Runnable tick=new Runnable(){ public void run(){ show(); h.postDelayed(this,1000); } };
  private TextView text(int sp,boolean bold){ TextView t=new TextView(this); t.setTextColor(Color.BLACK); t.setTextSize(sp); if(bold) t.setTypeface(Typeface.DEFAULT_BOLD); return t; }
  private Button button(boolean dark){ Button b=new Button(this); b.setAllCaps(false); b.setTextSize(22); b.setStateListAnimator(null); GradientDrawable g=new GradientDrawable(); g.setColor(dark?Color.BLACK:Color.WHITE); g.setStroke((int)(2*d),Color.BLACK); g.setCornerRadius(10*d); b.setBackground(g); b.setTextColor(dark?Color.WHITE:Color.BLACK); return b; }
  private void add(LinearLayout l,View v,int top,int height){ LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,height==0?-2:(int)(height*d)); p.topMargin=(int)(top*d); l.addView(v,p); }
  @Override protected void onCreate(Bundle b){ super.onCreate(b); d=getResources().getDisplayMetrics().density;
    LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); int p=(int)(32*d); l.setPadding(p,p,p,p); l.setBackgroundColor(Color.WHITE);
    TextView t=text(30,true); t.setText("USB-модем"); add(l,t,0,0); state=text(24,false); add(l,state,16,0);
    power=button(true); power.setOnClickListener(v->{ if(ModemService.on) ModemService.stop(this); else ModemService.start(this); show(); }); add(l,power,24,72);
    View line=new View(this); line.setBackgroundColor(Color.BLACK); add(l,line,36,2);
    t=text(24,true); t.setText("Потрачено трафика"); add(l,t,24,0); total=text(44,true); add(l,total,8,0); parts=text(20,false); add(l,parts,8,0); period=text(20,false); add(l,period,8,0);
    Button c=button(false); c.setText("Очистить статистику"); c.setOnClickListener(v->new AlertDialog.Builder(this).setMessage("Очистить статистику? Отсчёт начнётся заново с этой минуты.").setPositiveButton("Очистить",(x,y)->{ Stats.clear(this); show(); }).setNegativeButton("Отмена",null).show()); add(l,c,24,72);
    ScrollView s=new ScrollView(this); s.setBackgroundColor(Color.WHITE); s.setFitsSystemWindows(true); s.addView(l); setContentView(s);
    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},1); }
  private static void put(TextView v,String s){ if(!s.contentEquals(v.getText())) v.setText(s); } // no needless e-ink redraws
  private void show(){ SharedPreferences s=Stats.p(this); long r=s.getLong("rx",0),t=s.getLong("tx",0),a=s.getLong("since",0),u=s.getLong("until",0);
    put(state,ModemService.state); put(power,ModemService.on?"Выключить интернет":"Включить интернет"); put(total,Stats.size(r+t)); put(parts,"Получено "+Stats.size(r)+", отправлено "+Stats.size(t));
    put(period,a==0?"Данных пока нет":"С "+Stats.date(a)+" по "+Stats.date(u)); }
  @Override protected void onResume(){ super.onResume(); tick.run(); }
  @Override protected void onPause(){ h.removeCallbacks(tick); super.onPause(); }
}
