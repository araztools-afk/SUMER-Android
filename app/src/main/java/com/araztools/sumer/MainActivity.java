package com.araztools.sumer;

import com.araztools.sumer.bluetooth.SumerProtocol;
import com.araztools.sumer.bluetooth.ScanSessionStateMachine;
import com.araztools.sumer.data.local.DeviceHistoryEntity;
import com.araztools.sumer.data.local.ScanEntity;
import com.araztools.sumer.data.local.ScanSampleEntity;
import com.araztools.sumer.data.local.SumerDatabase;
import com.araztools.sumer.data.repository.DeviceHistoryStore;
import com.araztools.sumer.data.repository.ScanStorageWorker;

import android.Manifest;
import android.app.*;
import android.bluetooth.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import android.media.*;
import android.provider.MediaStore;
import android.content.ContentValues;
import android.net.Uri;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity {
  private final Handler handler=new Handler(Looper.getMainLooper());
  private final ArrayList<Integer> activeScan=new ArrayList<>();
  private final ArrayList<Integer> lastScan=new ArrayList<>();
  private final ArrayList<String> logs=new ArrayList<>();
  private final ArrayList<Integer> pinWave=new ArrayList<>();
  private final ArrayList<File> galleryFiles=new ArrayList<>();
  private double pinBaseline=Double.NaN,pinCalibrationSum=0;
  private int pinCalibrationCount=0,pinFrequency=200;
  private long pinCalibrationStart=0,lastPinToneAt=0;
  private String lastDeviceAddress="";
  private boolean reconnectEnabled=false;
  private boolean autoReconnect=true;
  private final int[] palette={0xff18bfff,0xff7c5cff,0xff20c997,0xffffb547,0xffef5b78};
  private int accent=0xff18bfff, last=-1,min=5001,max=-1,baud=9600,scanRows=4,scanCols=3,uiBrightness=100,uiSpectrum=210,outputVolume=70;
  private boolean dark=true,feedbackSound=true,feedbackVibe=true,alertSound=true,alertVibe=false,autoRunning=false,matrixScanActive=false;
  private String scanViewMode="CLASSIC"; private String appPassword=""; private boolean passwordUnlocked=false;
  private String language="en";
  private String projectName="SUMER";
  private String tab="HOME",alertMode="MANUAL";
  private TextView status,brand;
  private LinearLayout root,content,bottom;
  private BluetoothSocket socket;
  private Thread reader;
  private final ArrayList<BluetoothDevice> discoveredDevices=new ArrayList<>();
  private final ArrayList<String> discoveredLabels=new ArrayList<>();
  private ArrayAdapter<String> discoveredAdapter;
  private AlertDialog discoveryDialog;
  private BroadcastReceiver discoveryReceiver;
  private static final int BT_REQ=71;
  private SumerDatabase database;
  private ScanStorageWorker scanStorageWorker;
  private DeviceHistoryStore deviceHistoryStore;
  private String currentDeviceName="",currentDeviceAddress="";
  private boolean scanCapacityWarningShown=false;
  private final ScanSessionStateMachine scanSessionStateMachine=new ScanSessionStateMachine();
  private int bg(){return dark?Color.HSVToColor(new float[]{uiSpectrum,0.48f,Math.max(.035f,uiBrightness/1800f)}):0xffeef3f9;}
  private int panel(){return dark?0xff0b1730:0xffffffff;}
  private int panel2(){return dark?0xff102447:0xffe2eaf4;}
  private int fg(){return dark?0xfff4f8ff:0xff142238;}
  private int muted(){return dark?0xffa9bdd8:0xff62748b;}
  private int line(){return dark?0xff24517f:0xffd2ddea;}
  private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
  @Override public void onCreate(Bundle b){super.onCreate(b);
    database=SumerDatabase.getInstance(getApplicationContext());
    scanStorageWorker=new ScanStorageWorker(database,message->handler.post(()->toast("Scan storage: "+message)));
    deviceHistoryStore=new DeviceHistoryStore(database);
    android.content.SharedPreferences pref=getPreferences(0);dark=pref.getBoolean("dark",true);accent=pref.getInt("accent",0xff18bfff);feedbackSound=pref.getBoolean("feedbackSound",true);feedbackVibe=pref.getBoolean("feedbackVibe",true);alertSound=pref.getBoolean("alertSound",true);alertVibe=pref.getBoolean("alertVibe",false);baud=pref.getInt("baud",9600);scanRows=pref.getInt("scanRows",4);scanCols=pref.getInt("scanCols",3);uiBrightness=pref.getInt("uiBrightness",100);uiSpectrum=pref.getInt("uiSpectrum",210);outputVolume=pref.getInt("outputVolume",70);appPassword=pref.getString("appPassword","");scanViewMode=pref.getString("scanViewMode","CLASSIC");language=pref.getString("language","en");projectName=pref.getString("projectName","SUMER");autoReconnect=pref.getBoolean("autoReconnect",true);lastDeviceAddress=pref.getString("lastDeviceAddress","");getWindow().setNavigationBarColor(bg());getWindow().setStatusBarColor(bg());setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR);getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);if(!pref.getBoolean("activated",false)){registration();}else{shell();if(autoReconnect&&!lastDeviceAddress.isEmpty())handler.postDelayed(()->{if(Build.VERSION.SDK_INT<31||checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED)connectAddress(lastDeviceAddress);},900);}}
  private void persistSettings(){getPreferences(0).edit().putInt("uiBrightness",uiBrightness).putInt("uiSpectrum",uiSpectrum).putInt("outputVolume",outputVolume).putString("appPassword",appPassword).putBoolean("dark",dark).putInt("accent",accent).putBoolean("feedbackSound",feedbackSound).putBoolean("feedbackVibe",feedbackVibe).putBoolean("alertSound",alertSound).putBoolean("alertVibe",alertVibe).putInt("baud",baud).putInt("scanRows",scanRows).putInt("scanCols",scanCols).putString("scanViewMode",scanViewMode).putString("language",language).putString("projectName",projectName).putBoolean("autoReconnect",autoReconnect).apply();}
  private TextView txt(String s,int size,int color){TextView t=new TextView(this);t.setText(tr(s));t.setTextSize(size);t.setTextColor(color);t.setGravity(Gravity.CENTER_VERTICAL);if(dark&&size>=18)t.setShadowLayer(dp(3),0,dp(1),0x553caeff);return t;}
  private GradientDrawable shape(int color,int stroke){GradientDrawable d;if(dark){int top=Color.rgb(Math.min(255,Color.red(color)+7),Math.min(255,Color.green(color)+15),Math.min(255,Color.blue(color)+27));d=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,color});}else{d=new GradientDrawable();d.setColor(color);}d.setCornerRadius(dp(18));if(stroke!=0)d.setStroke(dp(1),dark?0xff286ca5:stroke);return d;}
  private LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setClipToPadding(false);return l;}
  private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(0);l.setGravity(Gravity.CENTER_VERTICAL);l.setClipToPadding(false);return l;}
  private void pad(View v,int a){v.setPadding(dp(a),dp(a),dp(a),dp(a));}
  private void registration(){
    LinearLayout page=col();page.setGravity(Gravity.CENTER);page.setPadding(dp(28),dp(24),dp(28),dp(24));page.setBackground(new android.graphics.drawable.Drawable(){Paint p=new Paint(3);public void draw(Canvas c){Rect b=getBounds();p.setShader(new LinearGradient(0,b.top,0,b.bottom,0xff010713,0xff071b3b,Shader.TileMode.CLAMP));c.drawRect(b,p);p.setShader(null);Path m=new Path();m.moveTo(b.left,b.height()*.58f);m.lineTo(b.width()*.22f,b.height()*.24f);m.lineTo(b.width()*.40f,b.height()*.42f);m.lineTo(b.width()*.57f,b.height()*.09f);m.lineTo(b.width()*.80f,b.height()*.48f);m.lineTo(b.right,b.height()*.22f);m.lineTo(b.right,b.bottom);m.lineTo(b.left,b.bottom);m.close();p.setShader(new LinearGradient(0,b.height()*.12f,0,b.bottom,0xff0752a0,0xff010713,Shader.TileMode.CLAMP));c.drawPath(m,p);p.setShader(null);p.setColor(0xff36aaff);p.setStrokeWidth(dp(2));p.setStyle(Paint.Style.STROKE);Path q=new Path();q.moveTo(b.width()*.22f,b.height()*.24f);q.lineTo(b.width()*.40f,b.height()*.42f);q.lineTo(b.width()*.57f,b.height()*.09f);q.lineTo(b.width()*.80f,b.height()*.48f);c.drawPath(q,p);p.setStyle(Paint.Style.FILL);}public void setAlpha(int a){}public void setColorFilter(android.graphics.ColorFilter f){}public int getOpacity(){return android.graphics.PixelFormat.OPAQUE;}});setContentView(page);
    TextView logo=txt("SUMER",46,fg());logo.setGravity(Gravity.CENTER);logo.setTypeface(null,1);logo.setLetterSpacing(.16f);logo.setShadowLayer(dp(12),0,0,0xff168dff);logo.setBackground(shape(panel(),accent));logo.setPadding(dp(18),dp(20),dp(18),dp(20));LinearLayout.LayoutParams logoP=new LinearLayout.LayoutParams(-1,dp(112));logoP.topMargin=dp(20);logoP.bottomMargin=dp(12);page.addView(logo,logoP);
    TextView sub=txt("MAGNETOMETRIC SURVEY SYSTEM",12,accent);sub.setGravity(Gravity.CENTER);sub.setLetterSpacing(.13f);sub.setShadowLayer(dp(5),0,0,0xff168dff);page.addView(sub);
    TextView title=txt("SERIAL REGISTRATION",19,fg());title.setGravity(Gravity.CENTER);title.setTypeface(null,1);page.addView(title);
    TextView hint=txt("Enter your personal activation code to unlock SUMER.",14,muted());hint.setGravity(Gravity.CENTER);hint.setPadding(0,dp(10),0,dp(22));page.addView(hint);
    EditText input=new EditText(this);input.setSingleLine(true);input.setTextColor(fg());input.setHintTextColor(muted());input.setHint(tr("Enter 8-digit serial number"));input.setBackground(shape(panel(),line()));pad(input,14);page.addView(input,new LinearLayout.LayoutParams(-1,dp(58)));
    TextView note=txt("One-time product registration. Enter the supplied SUMER serial number.",11,muted());note.setPadding(dp(4),dp(12),dp(4),dp(12));page.addView(note);
    Button activate=btn("ACTIVATE  →");LinearLayout.LayoutParams ap=new LinearLayout.LayoutParams(-1,dp(54));ap.topMargin=dp(8);page.addView(activate,ap);
    TextView error=txt("",13,0xffff647c);error.setGravity(Gravity.CENTER);page.addView(error);
    activate.setOnClickListener(v->{tap();String s=input.getText().toString().trim().toUpperCase(Locale.US);if(s.equals("13651365")){getPreferences(0).edit().putBoolean("activated",true).putString("license",s).apply();startWelcomeExperience();shell();}else {error.setText("Invalid serial format. Please check the code.");vibrate(200);}});
  }
  private Button btn(String s){Button b=new Button(this);b.setText(tr(s));b.setTextColor(0xffffffff);b.setAllCaps(false);b.setTextSize(14);GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xff159dff,0xff0645d9});g.setCornerRadius(dp(16));g.setStroke(dp(1),0xff55cfff);b.setBackground(g);b.setElevation(dp(4));return b;}
  private TextView label(String s){TextView t=txt(s,12,muted());t.setPadding(dp(2),dp(10),dp(2),dp(5));return t;}
  private void shell(){
    getWindow().setStatusBarColor(bg());getWindow().setNavigationBarColor(bg());getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
    root=col();root.setBackground(shape(bg(),0));root.setLayoutDirection(("fa".equals(language)||"ar".equals(language))?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);setContentView(root);
    LinearLayout top=row();top.setPadding(dp(16),dp(9),dp(16),dp(9));
    brand=txt("SUMER",25,fg());brand.setTypeface(null,1);brand.setLetterSpacing(.12f);brand.setShadowLayer(dp(8),0,0,0xff168dff);top.addView(brand,new LinearLayout.LayoutParams(0,dp(44),1));
    root.addView(top);
    status=txt("●  "+tr("DEVICE DISCONNECTED")+"     •     9600 "+tr("BAUD"),11,muted());status.setPadding(dp(16),dp(10),dp(16),dp(10));status.setBackground(shape(panel(),line()));LinearLayout.LayoutParams sl=new LinearLayout.LayoutParams(-1,dp(42));sl.setMargins(dp(14),0,dp(14),dp(10));root.addView(status,sl);status.setOnClickListener(v->{tap();show("DEVICE");});
    ScrollView scroll=new ScrollView(this);content=col();content.setPadding(dp(14),dp(4),dp(14),dp(18));scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
    bottom=row();bottom.setPadding(dp(8),dp(7),dp(8),dp(7));bottom.setBackground(shape(panel(),line()));bottom.setElevation(dp(8));root.addView(bottom,new LinearLayout.LayoutParams(-1,dp(60)));
    show(tab);
  }
  private ScanSessionStateMachine.Mode modeForTab(String name){
    if("MANUAL".equals(name))return ScanSessionStateMachine.Mode.MANUAL;
    if("AUTOMATIC".equals(name))return ScanSessionStateMachine.Mode.AUTOMATIC;
    return ScanSessionStateMachine.Mode.NONE;
  }
  private void show(String name){
    ScanSessionStateMachine.Mode nextMode=modeForTab(name);
    ScanSessionStateMachine.ModeChangeResult modeChange=scanSessionStateMachine.selectMode(nextMode);
    if(modeChange==ScanSessionStateMachine.ModeChangeResult.ABORTED_ACTIVE_SCAN){
      if(matrixScanActive)abortMatrixScan();
      else {scanSessionStateMachine.abortScan();autoRunning=false;}
    }
    if(nextMode!=ScanSessionStateMachine.Mode.AUTOMATIC&&autoRunning){
      autoRunning=false;
      scanSessionStateMachine.disarmAutomatic();
    }
    tab=name;content.removeAllViews();bottom.removeAllViews();
    if(name.equals("HOME"))home();else if(name.equals("LIVE"))live();else if(name.equals("PIN"))pin();else if(name.equals("AUTOMATIC"))automatic();else if(name.equals("MANUAL"))manual();else if(name.equals("SETTINGS"))settings();else if(name.equals("DEVICE"))device();else if(name.equals("TERMINAL"))terminal();else if(name.equals("GALLERY"))gallery();
    boolean landscape=getResources().getDisplayMetrics().widthPixels>getResources().getDisplayMetrics().heightPixels;String[] names=landscape?new String[]{"LIVE","PIN","AUTOMATIC","MANUAL"}:new String[]{"HOME","LIVE","PIN","AUTOMATIC","MANUAL","SETTINGS"};
    String[] icons=landscape?new String[]{"◉","⌖","▷","✥"}:new String[]{"⌂","◉","⌖","▷","✥","⚙"};
    for(int i=0;i<names.length;i++){final String n=names[i];TextView item=txt(icons[i]+"\n"+names[i],9,n.equals(tab)?accent:muted());item.setText(icons[i]+"\n"+tr(names[i]));item.setGravity(Gravity.CENTER);item.setOnClickListener(v->{tap();show(n);});bottom.addView(item,new LinearLayout.LayoutParams(0,-1,1));}
  }
  private void card(View v){v.setBackground(shape(panel(),line()));v.setElevation(dp(3));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(12);content.addView(v,p);}
  private TextView heading(String s){TextView t=txt(s,18,fg());t.setTypeface(null,1);t.setPadding(dp(2),dp(14),dp(2),dp(12));return t;}
  private void home(){
    content.addView(heading("MAGNETOMETRIC SURVEY"));
    TextView sub=txt("Single-channel acquisition workspace",12,muted());content.addView(sub);
    LinearLayout dev=row();TextView dt=txt("⌁   "+tr("DEVICE CONNECTION"),14,fg());dt.setTypeface(null,1);dev.addView(dt,new LinearLayout.LayoutParams(0,dp(54),1));TextView go=txt("CONNECT  ›",11,accent);dev.addView(go);dev.setPadding(dp(14),0,dp(14),0);dev.setBackground(shape(panel(),line()));dev.setOnClickListener(v->{tap();show("DEVICE");});LinearLayout.LayoutParams dlp=new LinearLayout.LayoutParams(-1,dp(54));dlp.topMargin=dp(18);dlp.bottomMargin=dp(18);content.addView(dev,dlp);
    LinearLayout r1=row();r1.addView(tile("◉","LIVE","Real-time view","LIVE"),new LinearLayout.LayoutParams(0,dp(154),1));space(r1);r1.addView(tile("⌖","PIN","Point survey","PIN"),new LinearLayout.LayoutParams(0,dp(154),1));LinearLayout.LayoutParams r1p=new LinearLayout.LayoutParams(-1,-2);r1p.bottomMargin=dp(16);content.addView(r1,r1p);
    LinearLayout r2=row();r2.addView(tile("▷","AUTOMATIC","Automatic scan","AUTOMATIC"),new LinearLayout.LayoutParams(0,dp(154),1));space(r2);r2.addView(tile("✥","MANUAL","Manual survey","MANUAL"),new LinearLayout.LayoutParams(0,dp(154),1));content.addView(r2,new LinearLayout.LayoutParams(-1,-2));
    LinearLayout r3=row();r3.addView(new View(this),new LinearLayout.LayoutParams(0,1,.5f));r3.addView(tile("▣","PROJECTS","Saved scan projects","GALLERY"),new LinearLayout.LayoutParams(0,dp(154),1));r3.addView(new View(this),new LinearLayout.LayoutParams(0,1,.5f));LinearLayout.LayoutParams r3p=new LinearLayout.LayoutParams(-1,-2);r3p.topMargin=dp(16);content.addView(r3,r3p);
    LinearLayout set=row();TextView st=txt("⚙   "+tr("SETTINGS"),14,fg());st.setTypeface(null,1);set.addView(st);set.setPadding(dp(16),0,dp(16),0);set.setBackground(shape(panel(),line()));set.setOnClickListener(v->{tap();show("SETTINGS");});LinearLayout.LayoutParams setp=new LinearLayout.LayoutParams(-1,dp(48));setp.topMargin=dp(18);content.addView(set,setp);
    TextView term=txt("OPEN DATA TERMINAL  →",11,accent);term.setGravity(Gravity.CENTER);term.setPadding(0,dp(16),0,dp(8));term.setOnClickListener(v->{tap();show("TERMINAL");});content.addView(term);
  }
  private void space(LinearLayout r){View s=new View(this);r.addView(s,new LinearLayout.LayoutParams(dp(10),1));}
  private View tile(String icon,String title,String desc,String dest){
    LinearLayout box=col();box.setGravity(Gravity.CENTER);box.setPadding(dp(10),dp(12),dp(10),dp(12));box.setBackground(shape(panel(),line()));box.setElevation(dp(2));
    TextView i=txt(icon,36,accent);i.setGravity(Gravity.CENTER);box.addView(i,new LinearLayout.LayoutParams(-1,dp(58)));
    TextView t=txt(title,15,fg());t.setGravity(Gravity.CENTER);t.setTypeface(null,1);box.addView(t);
    TextView d=txt(desc,10,muted());d.setGravity(Gravity.CENTER);box.addView(d);
    box.setOnClickListener(v->{tap();show(dest);});return box;
  }
  private void stats(){
    LinearLayout r=row();String[] heads={"CURRENT","MIN","MAX"};String[] vals={last<0?"—":""+last,min>5000?"—":""+min,max<0?"—":""+max};
    for(int i=0;i<3;i++){LinearLayout c=col();c.setGravity(Gravity.CENTER);c.setPadding(dp(5),dp(10),dp(5),dp(10));c.setBackground(shape(panel(),line()));TextView h=txt(heads[i],9,muted());h.setGravity(Gravity.CENTER);c.addView(h);TextView v=txt(vals[i],18,i==0?accent:fg());v.setGravity(Gravity.CENTER);v.setTypeface(null,1);c.addView(v);LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,dp(66),1);cp.setMargins(dp(2),0,dp(2),0);r.addView(c,cp);}content.addView(r);
  }
  private void live(){
    content.addView(heading("LIVE MONITOR"));content.addView(txt("One live block • previous frame is replaced",12,muted()));stats();
    TextView block=txt(last<0?"WAITING FOR DATA":""+last,36,0xffffffff);block.setGravity(Gravity.CENTER);block.setTypeface(null,1);block.setBackground(shape(scanColor(last<0?0:last,min>5000?0:min,max<0?5000:max),0));LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,dp(190));bp.topMargin=dp(14);bp.bottomMargin=dp(12);content.addView(block,bp);
    
    testDataInput("MANUAL LIVE DATA INPUT");
    Button pause=btn("CLEAR LIVE MIN / MAX");pause.setOnClickListener(v->{tap();min=5001;max=-1;last=-1;show("LIVE");});content.addView(pause);
  }
  private void manual(){
    content.addView(heading("MANUAL SURVEY"));
    content.addView(txt("Zigzag matrix survey • starts at bottom-left and proceeds column by column.",12,muted()));
    galleryButton();
    stats();scanControls();scanTestButton();testDataInput("MANUAL TEST DATA INPUT");
    scanVisualization();
  }
  private void scanControls(){
    content.addView(heading("SCAN GRID"));
    LinearLayout grid=row();EditText rowsField=numberField("Rows",scanRows);EditText colsField=numberField("Columns",scanCols);EditText projectField=new EditText(this);projectField.setSingleLine(true);projectField.setText(projectName);projectField.setHint(tr("Project name"));projectField.setTextColor(fg());projectField.setHintTextColor(muted());projectField.setBackground(shape(panel(),line()));pad(projectField,10);projectField.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
    grid.addView(rowsField,new LinearLayout.LayoutParams(0,dp(54),.8f));View gap=new View(this);grid.addView(gap,new LinearLayout.LayoutParams(dp(6),1));grid.addView(colsField,new LinearLayout.LayoutParams(0,dp(54),.8f));View gap2=new View(this);grid.addView(gap2,new LinearLayout.LayoutParams(dp(6),1));grid.addView(projectField,new LinearLayout.LayoutParams(0,dp(54),1.5f));content.addView(grid);
    Button save=btn("APPLY ROWS / COLUMNS");save.setOnClickListener(v->{tap();try{int r=Integer.parseInt(rowsField.getText().toString().trim()),c=Integer.parseInt(colsField.getText().toString().trim());if(r<1||r>50||c<1||c>50||r*c>2500)throw new Exception();scanRows=r;scanCols=c;String pn=projectField.getText().toString().trim();if(!pn.isEmpty())projectName=pn;persistSettings();toast("Grid set to "+r+" rows × "+c+" columns");show(tab);}catch(Exception e){toast("Rows and columns must be 1–50");}});content.addView(save);
    TextView dimensions=txt(tr("ACTIVE GRID")+": "+scanRows+" × "+scanCols+"  •  "+(scanRows*scanCols)+" "+tr("CELLS"),11,accent);dimensions.setPadding(dp(4),dp(8),dp(4),dp(10));content.addView(dimensions);
    Button history=btn("OPEN SCAN DATA HISTORY");
    history.setOnClickListener(v->{tap();showScanHistory();});
    content.addView(history);
  }

  private void showScanHistory(){
    new Thread(()->{
      try{
        List<ScanEntity> scans=database.scanDao().getRecentScans();
        handler.post(()->{
          if(scans.isEmpty()){toast("No saved scan data yet");return;}
          java.text.SimpleDateFormat format=new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm:ss",Locale.getDefault());
          String[] labels=new String[scans.size()];
          for(int i=0;i<scans.size();i++){
            ScanEntity scan=scans.get(i);
            String state=scan.isComplete?"COMPLETE":"INCOMPLETE";
            labels[i]=format.format(new Date(scan.startedAt))+" • "+scan.mode+" • "+scan.sampleCount+" values • "+state;
          }
          new AlertDialog.Builder(this)
            .setTitle("SCAN DATA HISTORY")
            .setItems(labels,(dialog,which)->showScanDetails(scans.get(which)))
            .setNegativeButton(tr("Close"),null)
            .show();
        });
      }catch(Exception error){
        handler.post(()->toast("Could not read scan history: "+error.getMessage()));
      }
    },"SUMER-Scan-History").start();
  }

  private void showScanDetails(ScanEntity scan){
    new Thread(()->{
      try{
        List<ScanSampleEntity> samples=database.scanDao().getSamples(scan.id);
        StringBuilder preview=new StringBuilder();
        int limit=Math.min(40,samples.size());
        for(int i=0;i<limit;i++){
          if(i>0)preview.append(", ");
          preview.append(samples.get(i).value);
        }
        StringBuilder detail=new StringBuilder();
        detail.append("ID: ").append(scan.id).append("\n");
        detail.append("Mode: ").append(scan.mode).append("\n");
        detail.append("Device: ").append(scan.deviceName).append("\n");
        detail.append("Address: ").append(scan.deviceAddress).append("\n");
        detail.append("Grid: ").append(scan.rows).append(" × ").append(scan.columns).append("\n");
        detail.append("Samples: ").append(scan.sampleCount).append("\n");
        detail.append("Minimum: ").append(scan.minValue<0?"—":scan.minValue).append("\n");
        detail.append("Maximum: ").append(scan.maxValue<0?"—":scan.maxValue).append("\n");
        detail.append("Status: ").append(scan.isComplete?"COMPLETE":"INCOMPLETE").append("\n");
        detail.append("First values: ").append(preview.length()==0?"—":preview);
        if(samples.size()>limit)detail.append("\n… ").append(samples.size()-limit).append(" more values");
        handler.post(()->new AlertDialog.Builder(this)
          .setTitle("SCAN #"+scan.id)
          .setMessage(detail.toString())
          .setPositiveButton(tr("Close"),null)
          .show());
      }catch(Exception error){
        handler.post(()->toast("Could not read scan details: "+error.getMessage()));
      }
    },"SUMER-Scan-Details").start();
  }

  private void scanTestButton(){
    boolean testActive=scanSessionStateMachine.isTestScan();
    Button test=btn(testActive?"■  "+tr("FINISH TEST SCAN")+" • "+activeScan.size()+" "+tr("VALUES"):(matrixScanActive?"■  "+tr("SCAN IN PROGRESS"):"▶  "+tr("START TEST SCAN")));
    test.setEnabled(testActive||!matrixScanActive);
    test.setOnClickListener(v->{
      tap();
      if(testActive){
        if(scanSessionStateMachine.finishTestScan())finishMatrixScan();
      }else if(!matrixScanActive){
        if(scanSessionStateMachine.beginTestScan()){
          startMatrixScan(scanSessionStateMachine.getRecordingMode().name());
          toast("Test scan started. Enter values in zigzag order.");
        }else{
          toast("Test scan is available only in MANUAL or AUTOMATIC mode.");
        }
      }
      show(tab);
    });
    content.addView(test);
  }
  private EditText numberField(String hint,int value){EditText e=new EditText(this);e.setSingleLine(true);e.setInputType(2);e.setText(""+value);e.setHint(tr(hint));e.setTextColor(fg());e.setHintTextColor(muted());e.setBackground(shape(panel(),line()));pad(e,12);return e;}
  private void testDataInput(String title){
    content.addView(heading(title));LinearLayout panelBox=col();panelBox.setPadding(dp(12),dp(10),dp(12),dp(12));panelBox.setBackground(shape(panel(),line()));
    panelBox.addView(txt("Enter a test reading (0–5000) as if it arrived from the scanner.",11,muted()));
    EditText data=numberField("Received value",0);data.setText("");LinearLayout.LayoutParams dp1=new LinearLayout.LayoutParams(-1,dp(54));dp1.topMargin=dp(8);panelBox.addView(data,dp1);
    Button inject=btn("INJECT TEST DATA");inject.setOnClickListener(v->{tap();try{int n=Integer.parseInt(data.getText().toString().trim());if(n<0||n>5000)throw new Exception();accept(n);data.setText("");toast("Test value received: "+n);}catch(Exception e){toast("Enter an integer from 0 to 5000");}});
    LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,dp(48));bp.topMargin=dp(8);panelBox.addView(inject,bp);card(panelBox);
  }
  private void automatic(){
    content.addView(heading("AUTOMATIC SURVEY"));content.addView(txt("Automatic acquisition • zigzag path from the bottom-left corner.",12,muted()));galleryButton();stats();scanControls();scanTestButton();
    TextView state=txt(autoRunning?"●  "+tr("ACQUISITION ACTIVE"):"○  "+tr("READY"),17,autoRunning?0xff20c997:muted());state.setGravity(Gravity.CENTER);state.setBackground(shape(panel(),line()));
    LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(72));p.topMargin=dp(12);content.addView(state,p);
    Button b=btn(autoRunning?"■  STOP SESSION":"▶  START SESSION");b.setOnClickListener(v->{tap();if(!autoRunning){if(scanSessionStateMachine.armAutomatic()){autoRunning=true;matrixScanActive=false;activeScan.clear();lastScan.clear();toast("Automatic session ready — waiting for scan marker");}else{toast("Could not arm automatic session.");}}else{if(matrixScanActive)finishMatrixScan();autoRunning=false;scanSessionStateMachine.disarmAutomatic();toast("Automatic scan session stopped");}show("AUTOMATIC");});content.addView(b);
    testDataInput("MANUAL TEST DATA RECEIVER");
    scanVisualization();
    content.addView(txt("Test values enter the same display pipeline; no synthetic readings are generated automatically.",11,muted()));
  }
  private void pin(){
    content.addView(heading("PIN POINT SURVEY"));
    content.addView(txt("First 2 seconds establish the baseline. The sine trace and square-wave tone respond to deviations.",12,muted()));
    stats();
    String base=Double.isNaN(pinBaseline)?tr("CALIBRATING")+" — "+pinCalibrationCount+" "+tr("samples"):String.format(Locale.US,tr("BASELINE %.1f  •  CURRENT Δ %+d  •  TONE %d Hz"),pinBaseline,last<0?0:(int)Math.round(last-pinBaseline),pinFrequency);
    TextView info=txt(base,12,accent);info.setPadding(dp(8),dp(12),dp(8),dp(12));card(info);
    View wave=new View(this){protected void onDraw(Canvas canvas){super.onDraw(canvas);float w=getWidth(),h=getHeight();Paint p=new Paint(3);p.setColor(line());p.setStrokeWidth(dp(1));canvas.drawLine(0,h/2,w,h/2,p);p.setColor(accent);p.setStrokeWidth(dp(2));p.setStyle(Paint.Style.STROKE);Path path=new Path();int n=Math.max(80,pinWave.size());for(int i=0;i<n;i++){float x=(w-8)*i/Math.max(1,n-1)+4;float amp=dp(12);if(!pinWave.isEmpty()){int v=pinWave.get(Math.min(pinWave.size()-1,(int)((long)i*pinWave.size()/n)));amp=Math.min(h*.42f,dp(12)+Math.abs(v)*h/10000f);}float y=h/2-(float)Math.sin(i*.18)*amp;if(i==0)path.moveTo(x,y);else path.lineTo(x,y);}canvas.drawPath(path,p);p.setStyle(Paint.Style.FILL);}};
    wave.setBackground(shape(panel(),line()));LinearLayout.LayoutParams wp=new LinearLayout.LayoutParams(-1,dp(150));wp.bottomMargin=dp(12);content.addView(wave,wp);content.addView(heading("SIGNAL DEPTH PROFILE"));View depth=new View(this){protected void onDraw(Canvas c){float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;Paint p=new Paint(3);p.setColor(line());c.drawLine(0,h/2,w,h/2,p);p.setColor(0xffef4444);c.drawLine(0,h*.15f,w,h*.15f,p);p.setColor(0xff258cff);c.drawLine(0,h*.85f,w,h*.85f,p);p.setTextSize(dp(10));p.setColor(fg());c.drawText("PEAK "+(pinWave.isEmpty()?0:Collections.max(pinWave)),dp(6),dp(14),p);c.drawText("ZERO 0",dp(6),h/2-dp(4),p);c.drawText("DEPTH "+(pinWave.isEmpty()?0:Collections.min(pinWave)),dp(6),h-dp(5),p);if(pinWave.isEmpty())return;Path path=new Path();p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));float delta=pinWave.get(pinWave.size()-1);float amp=Math.min(h*.38f,Math.abs(delta)*h/6500f);for(int x=0;x<w;x+=2){float q=(x-w*.5f)/(w*.19f);float influence=(float)Math.exp(-q*q*1.35f);float y=h*.5f-(delta>=0?1:-1)*amp*influence;if(x==0)path.moveTo(x,y);else path.lineTo(x,y);}p.setColor(delta>=0?0xffef4444:0xff268cff);c.drawPath(path,p);}};depth.setBackground(shape(panel(),line()));LinearLayout.LayoutParams dpp=new LinearLayout.LayoutParams(-1,dp(130));dpp.bottomMargin=dp(12);content.addView(depth,dpp);
    EditText name=new EditText(this);name.setSingleLine(true);name.setHint("Point name / ID");name.setTextColor(fg());name.setHintTextColor(muted());name.setBackground(shape(panel(),line()));pad(name,12);content.addView(name);
    Button b=btn("SAVE CURRENT VALUE AS POINT");b.setOnClickListener(v->{tap();if(last<0){toast("No measurement received yet");return;}String n=name.getText().toString().trim();if(n.isEmpty())n=tr("Point ")+(pinRecords().size()+1);ArrayList<String> points=pinRecords();points.add(0,n+" | "+last+" | "+new Date());getPreferences(0).edit().putString("pinRecords",joinLines(points)).apply();toast("Point saved permanently");show("PIN");});content.addView(b);
    testDataInput("MANUAL PIN DATA INPUT");
    content.addView(heading("SAVED POINTS"));for(String p:pinRecords()){TextView t=txt("⌖   "+p,13,fg());t.setPadding(dp(10),dp(9),dp(10),dp(9));card(t);}
  }
  private int scanColor(int value,int lo,int hi){
    float t=hi<=lo?0.5f:Math.max(0f,Math.min(1f,(value-lo)/(float)(hi-lo)));
    int[] stops={0xff174bdb,0xff00b9d6,0xff16b86a,0xffffc629,0xffed3b32};
    float p=t*(stops.length-1);int k=Math.min(stops.length-2,(int)p);float u=p-k;
    int a=stops[k],b=stops[k+1];int r=(int)(((a>>16)&255)*(1-u)+((b>>16)&255)*u),g=(int)(((a>>8)&255)*(1-u)+((b>>8)&255)*u),bl=(int)((a&255)*(1-u)+(b&255)*u);
    return 0xff000000|(r<<16)|(g<<8)|bl;
  }
  private ArrayList<Integer> scanDisplayValues(){return new ArrayList<>(matrixScanActive?activeScan:lastScan);}
  private void scanVisualization(){
    Button mode=btn(tr("VIEW MODE: ")+("AI".equals(scanViewMode)?tr("Interpolation"):tr("Basic"))+"  •  "+tr("TAP TO SWITCH"));
    mode.setOnClickListener(v->{tap();scanViewMode="AI".equals(scanViewMode)?"CLASSIC":"AI";persistSettings();show(tab);});
    content.addView(mode);
    ArrayList<Integer> values=scanDisplayValues();
    int lo=5000,hi=0;for(int v:values){lo=Math.min(lo,v);hi=Math.max(hi,v);}
    if(values.isEmpty()){lo=0;hi=5000;}
    final ArrayList<Integer> data=values;final int low=lo,high=hi;final int[] bounds=scanBounds(data,scanRows,scanCols);final int displayRows=data.isEmpty()||!"AI".equals(scanViewMode)?scanRows:bounds[1]-bounds[0]+1;final int displayCols=data.isEmpty()||!"AI".equals(scanViewMode)?scanCols:bounds[3]-bounds[2]+1;
    content.addView(heading(tr("SCAN COLOUR MAP")+" • "+values.size()+" / "+(scanRows*scanCols)+" "+tr("VALUES")));
    content.addView(txt(tr("MIN")+" "+(values.isEmpty()?"—":lo)+"   "+tr("MAX")+" "+(values.isEmpty()?"—":hi)+"   "+tr("GRID")+" "+displayRows+" × "+displayCols+"   •   "+tr("ZIGZAG FROM BOTTOM-LEFT"),11,muted()));
    View map;
    if("AI".equals(scanViewMode)){
      final Bitmap heatmap=data.isEmpty()?null:createAiHeatmap(data,displayRows,displayCols,bounds[0],bounds[2],low,high);
      map=new View(this){
        protected void onMeasure(int ws,int hs){int width=MeasureSpec.getSize(ws);float cell=Math.min(width/(float)displayCols,dp(500)/(float)displayRows);setMeasuredDimension(width,(int)(cell*displayRows));}
        protected void onDraw(Canvas canvas){
          super.onDraw(canvas);float cell=Math.min(getWidth()/(float)displayCols,dp(500)/(float)displayRows);float offset=(getWidth()-cell*displayCols)/2;
          if(heatmap==null){Paint wait=new Paint(3);wait.setColor(muted());wait.setTextSize(dp(13));wait.setTextAlign(Paint.Align.CENTER);canvas.drawText(tr("INTERPOLATION • WAITING FOR DATA"),getWidth()/2f,getHeight()/2f,wait);return;}
          Paint smooth=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);smooth.setFilterBitmap(true);
          canvas.drawBitmap(heatmap,null,new RectF(offset,0,offset+cell*displayCols,cell*displayRows),smooth);
        }
      };
      map.setBackgroundColor(panel());
    }else{
      map=new View(this){
        protected void onMeasure(int ws,int hs){int width=MeasureSpec.getSize(ws);float cell=Math.min(width/(float)scanCols,dp(500)/(float)scanRows);setMeasuredDimension(width,(int)(cell*scanRows));}
        protected void onDraw(Canvas canvas){
          super.onDraw(canvas);float cell=Math.min(getWidth()/(float)scanCols,dp(500)/(float)scanRows);float offset=(getWidth()-cell*scanCols)/2;
          Paint p=new Paint(3);p.setTextAlign(Paint.Align.CENTER);
          for(int i=0;i<scanRows*scanCols;i++){
            int[] rc=scanCell(i);float x=offset+rc[1]*cell,y=rc[0]*cell;
            if(i<data.size()){p.setColor(scanColor(data.get(i),low,high));canvas.drawRect(x,y,x+cell,y+cell,p);}
            p.setColor(0x887f929f);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));canvas.drawRect(x+dp(.5f),y+dp(.5f),x+cell-dp(.5f),y+cell-dp(.5f),p);p.setStyle(Paint.Style.FILL);
            if(i<data.size()){
              if(matrixScanActive&&i==data.size()-1){p.setColor(0xffffffff);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2.5f));canvas.drawRect(x+dp(2),y+dp(2),x+cell-dp(2),y+cell-dp(2),p);p.setStyle(Paint.Style.FILL);}
              p.setColor(0xffffffff);p.setTextSize(dp(9));canvas.drawText("#"+(i+1),x+cell/2,y+cell*.42f,p);
              p.setTextSize(dp(13));canvas.drawText(""+data.get(i),x+cell/2,y+cell*.72f,p);
            }
          }
        }
      };
      map.setBackgroundColor(panel());
    }
    LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(-1,-2);mp.bottomMargin=dp(10);content.addView(map,mp);
    if("AI".equals(scanViewMode)){
      LinearLayout legend=col();TextView range=txt(tr("LOW")+"  "+(values.isEmpty()?"—":low)+"                                         "+tr("HIGH")+"  "+(values.isEmpty()?"—":high),10,muted());legend.addView(range);
      View gradient=new View(this);GradientDrawable spectrum=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xff174bdb,0xff00b9d6,0xff16b86a,0xffffc629,0xffed3b32});spectrum.setCornerRadius(dp(5));gradient.setBackground(spectrum);legend.addView(gradient,new LinearLayout.LayoutParams(-1,dp(9)));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(12);content.addView(legend,lp);
    }
    if(values.isEmpty())return;
    content.addView(heading("SCAN GRAPH"));
    View chart=new View(this){protected void onDraw(Canvas canvas){super.onDraw(canvas);float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;Paint p=new Paint(3);p.setColor(line());p.setStrokeWidth(dp(1));for(int i=1;i<4;i++)canvas.drawLine(0,h*i/4,w,h*i/4,p);p.setColor(accent);p.setStrokeWidth(dp(2));p.setStyle(Paint.Style.STROKE);Path path=new Path();for(int i=0;i<data.size();i++){float x=data.size()==1?w/2:(w-8)*i/(data.size()-1)+4;float y=h-4-(data.get(i)/5000f)*(h-8);if(i==0)path.moveTo(x,y);else path.lineTo(x,y);}canvas.drawPath(path,p);p.setStyle(Paint.Style.FILL);}};
    chart.setBackground(shape(panel(),line()));LinearLayout.LayoutParams chartP=new LinearLayout.LayoutParams(-1,dp(150));chartP.bottomMargin=dp(14);content.addView(chart,chartP);
    Button preview3d=btn("GENERATE 3D SURFACE");preview3d.setOnClickListener(v->{tap();if(scanRows<2||scanCols<2||values.size()<4){toast("A 3D surface needs at least a 2 × 2 measured area");return;}Bitmap surface=renderPerspectiveScan(values,scanRows,scanCols);ImageView image=new ImageView(this);image.setImageBitmap(surface);image.setAdjustViewBounds(true);image.setScaleType(ImageView.ScaleType.FIT_CENTER);final float[] touch={0,0,1};image.setOnTouchListener((view,event)->{if(event.getPointerCount()>1){float dx=event.getX(0)-event.getX(1),dy=event.getY(0)-event.getY(1);float dist=(float)Math.sqrt(dx*dx+dy*dy);if(event.getAction()==MotionEvent.ACTION_MOVE){float scale=Math.max(.65f,Math.min(2.8f,dist/220f));image.setScaleX(scale);image.setScaleY(scale);}return true;}if(event.getAction()==MotionEvent.ACTION_DOWN){touch[0]=event.getX();touch[1]=image.getRotationY();return true;}if(event.getAction()==MotionEvent.ACTION_MOVE){image.setRotationY(touch[1]+(event.getX()-touch[0])*.45f);return true;}return true;});LinearLayout holder=col();holder.setGravity(Gravity.CENTER);holder.addView(image,new LinearLayout.LayoutParams(-1,dp(360)));TextView hint=txt("DRAG TO ROTATE  •  PINCH TO ZOOM",11,muted());hint.setGravity(Gravity.CENTER);holder.addView(hint);Button full=btn("FULL SCREEN");holder.addView(full);Dialog dialog=new Dialog(this);dialog.setContentView(holder);full.setOnClickListener(x->{tap();Dialog fd=new Dialog(this,android.R.style.Theme_Black_NoTitleBar_Fullscreen);ImageView big=new ImageView(this);big.setImageBitmap(surface);big.setScaleType(ImageView.ScaleType.FIT_CENTER);big.setOnTouchListener((view,event)->{if(event.getPointerCount()==1){if(event.getAction()==MotionEvent.ACTION_DOWN){touch[0]=event.getX();touch[1]=big.getRotationY();return true;}if(event.getAction()==MotionEvent.ACTION_MOVE){big.setRotationY(touch[1]+(event.getX()-touch[0])*.45f);return true;}}if(event.getPointerCount()>1&&event.getAction()==MotionEvent.ACTION_MOVE){float dx=event.getX(0)-event.getX(1),dy=event.getY(0)-event.getY(1);float scale=Math.max(.6f,Math.min(3f,(float)Math.sqrt(dx*dx+dy*dy)/220f));big.setScaleX(scale);big.setScaleY(scale);}return true;});fd.setContentView(big);fd.show();fd.getWindow().setLayout(-1,-1);});dialog.setOnDismissListener(d->surface.recycle());dialog.show();dialog.getWindow().setLayout(-1,-2);});content.addView(preview3d);
  }
  private int[] scanBounds(ArrayList<Integer> values,int rows,int cols){int minR=rows-1,maxR=0,minC=cols-1,maxC=0;for(int i=0;i<values.size();i++){int[] rc=scanCell(i);minR=Math.min(minR,rc[0]);maxR=Math.max(maxR,rc[0]);minC=Math.min(minC,rc[1]);maxC=Math.max(maxC,rc[1]);}return new int[]{minR,maxR,minC,maxC};}
  private Bitmap createAiHeatmap(ArrayList<Integer> values,int rows,int cols,int originRow,int originCol,int low,int high){
    Bitmap bitmap=Bitmap.createBitmap(cols,rows,Bitmap.Config.ARGB_8888);
    int[] pixels=new int[rows*cols];
    for(int r=0;r<rows;r++)for(int c=0;c<cols;c++){
      double weighted=0,weightTotal=0;boolean exact=false;double interpolated=0;
      for(int i=0;i<values.size();i++){
        int[] point=scanCell(i);double dr=(r+originRow)-point[0],dc=(c+originCol)-point[1];double distance=dr*dr+dc*dc;
        if(distance<0.0001){interpolated=values.get(i);exact=true;break;}
        double weight=1.0/(distance+0.12);weighted+=weight*values.get(i);weightTotal+=weight;
      }
      if(!exact)interpolated=weightTotal>0?weighted/weightTotal:0;
      pixels[r*cols+c]=scanColor((int)Math.round(interpolated),low,high);
    }
    bitmap.setPixels(pixels,0,cols,0,0,cols,rows);
    return bitmap;
  }
  private void settings(){
    content.addView(heading("SETTINGS"));content.addView(label("APPEARANCE"));
    addChoice("Theme",new String[]{"Dark","Light"},dark?0:1,i->{dark=i==0;persistSettings();shell();});
    addChoice("Accent colour",new String[]{"Ice blue","Violet","Emerald","Amber","Rose"},paletteIndex(),i->{accent=palette[i];persistSettings();shell();});
    content.addView(label("VISUAL TUNING"));addSlider("Colour spectrum",0,360,uiSpectrum,v->{uiSpectrum=v;accent=Color.HSVToColor(new float[]{v,0.82f,Math.max(.35f,uiBrightness/100f)});persistSettings();shell();});addSlider("Theme brightness",35,100,uiBrightness,v->{uiBrightness=v;accent=Color.HSVToColor(new float[]{uiSpectrum,0.82f,v/100f});persistSettings();shell();});content.addView(label("TOUCH FEEDBACK"));addCheck("Button and tab sound",feedbackSound,v->{feedbackSound=v;persistSettings();});addCheck("Button and tab vibration",feedbackVibe,v->{feedbackVibe=v;persistSettings();});
    addChoice("Feedback",new String[]{"Sound","Vibration","Both","None"},feedbackSound&&feedbackVibe?2:feedbackSound?0:feedbackVibe?1:3,i->{feedbackSound=i==0||i==2;feedbackVibe=i==1||i==2;persistSettings();});
    content.addView(label("SIGNAL ALERTS  •  MANUAL"));
    addChoice("Alert output",new String[]{"Speaker","Vibration","Both","None"},alertSound&&alertVibe?2:alertSound?0:alertVibe?1:3,i->{alertSound=i==0||i==2;alertVibe=i==1||i==2;persistSettings();});
    content.addView(label("SIGNAL OUTPUT"));addSlider("PIN / LIVE audio volume",0,100,outputVolume,v->{outputVolume=v;persistSettings();});content.addView(label("APPLICATION SECURITY"));Button passwordButton=btn(appPassword.isEmpty()?"SET APPLICATION PASSWORD":"CHANGE APPLICATION PASSWORD");passwordButton.setOnClickListener(v->{tap();passwordSetup();});content.addView(passwordButton);content.addView(label("CONNECTION"));
    addChoice("Baud rate",new String[]{"1200","2400","4800","9600","19200","38400","57600","115200"},baudIndex(),i->{int[] a={1200,2400,4800,9600,19200,38400,57600,115200};baud=a[i];persistSettings();updateStatus();});
    addChoice("Automatic reconnect",new String[]{"On","Off"},autoReconnect?0:1,i->{autoReconnect=i==0;persistSettings();});
    content.addView(label("LANGUAGE"));
    String[] langs={"English (US)","Persian","Arabic","Russian","Turkish","German"};String[] codes={"en","fa","ar","ru","tr","de"};int selected=0;for(int i=0;i<codes.length;i++)if(codes[i].equals(language))selected=i;
    addChoice("Language",langs,selected,i->{language=codes[i];persistSettings();shell();});
    TextView about=txt("SUMER • MAGNETOMETRIC SURVEY SYSTEM\nSingle-channel prototype • Android",12,muted());about.setPadding(dp(4),dp(20),dp(4),dp(20));content.addView(about);
  }
  private interface BoolChange{void accept(boolean value);}
  private void addCheck(String title,boolean checked,BoolChange action){CheckBox cb=new CheckBox(this);cb.setText(tr(title));cb.setTextColor(fg());cb.setButtonTintList(android.content.res.ColorStateList.valueOf(accent));cb.setChecked(checked);cb.setOnCheckedChangeListener((v,on)->{action.accept(on);tap();});LinearLayout box=col();box.setPadding(dp(12),dp(4),dp(12),dp(4));box.setBackground(shape(panel(),line()));box.addView(cb);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(7);content.addView(box,p);}
  private interface IntChange{void accept(int value);}
  private void addSlider(String title,int minV,int maxV,int value,IntChange changed){LinearLayout box=col();box.setPadding(dp(13),dp(8),dp(13),dp(8));box.setBackground(shape(panel(),line()));TextView t=txt(title+" • "+value,13,fg());box.addView(t);SeekBar bar=new SeekBar(this);bar.setMax(maxV-minV);bar.setProgress(Math.max(0,Math.min(maxV-minV,value-minV)));bar.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));bar.setThumbTintList(android.content.res.ColorStateList.valueOf(accent));bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int p,boolean u){t.setText(title+" • "+(p+minV));if(u)changed.accept(p+minV);}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){tap();if(title.equals("Colour spectrum")||title.equals("Theme brightness"))shell();}});box.addView(bar);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(9);content.addView(box,p);}
  private void passwordSetup(){LinearLayout box=col();EditText a=new EditText(this);a.setHint("New password (4+ characters)");a.setInputType(129);EditText b=new EditText(this);b.setHint("Confirm password");b.setInputType(129);box.addView(a);box.addView(b);new AlertDialog.Builder(this).setTitle("Application password").setView(box).setNegativeButton("CANCEL",null).setPositiveButton("SAVE",(d,w)->{String x=a.getText().toString(),y=b.getText().toString();if(x.length()<4||!x.equals(y)){toast("Passwords must match and contain at least 4 characters");return;}appPassword=x;persistSettings();toast("Application password saved");}).show();}
  private int paletteIndex(){for(int i=0;i<palette.length;i++)if(palette[i]==accent)return i;return 0;}
  private int baudIndex(){int[] a={1200,2400,4800,9600,19200,38400,57600,115200};for(int i=0;i<a.length;i++)if(a[i]==baud)return i;return 3;}
  interface Pick{void choose(int i);}
  private void addChoice(String title,String[] opts,int selected,Pick pick){
    LinearLayout box=col();box.setPadding(dp(13),dp(8),dp(13),dp(8));box.setBackground(shape(panel(),line()));
    TextView t=txt(title,13,fg());box.addView(t);
    Spinner sp=new Spinner(this);ArrayAdapter<String>a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,opts);
    for(int i=0;i<opts.length;i++)opts[i]=tr(opts[i]);sp.setAdapter(a);sp.setSelection(Math.max(0,Math.min(selected,opts.length-1)));
    sp.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
      private int previous=Math.max(0,Math.min(selected,opts.length-1));
      public void onNothingSelected(android.widget.AdapterView<?>p){}
      public void onItemSelected(android.widget.AdapterView<?>p,View v,int pos,long id){
        if(pos==previous)return;previous=pos;pick.choose(pos);tap();
      }
    });
    box.addView(sp);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(9);content.addView(box,p);
  }
  private void device(){
    content.addView(heading("DEVICE CONNECTION"));content.addView(txt("Bluetooth Classic / SPP • paired devices",12,muted()));
    Button c=btn("SEARCH / SELECT BLUETOOTH DEVICE");c.setOnClickListener(v->{tap();chooseDevice();});content.addView(c);
    Button history=btn("DEVICE HISTORY");
    history.setOnClickListener(v->{tap();showDeviceHistory();});
    content.addView(history);
    Button d=btn("DISCONNECT");d.setOnClickListener(v->{tap();disconnect();});content.addView(d);
    addChoice("Baud rate",new String[]{"1200","2400","4800","9600","19200","38400","57600","115200"},baudIndex(),i->{int[] a={1200,2400,4800,9600,19200,38400,57600,115200};baud=a[i];persistSettings();updateStatus();});
    content.addView(txt("Pair the scanner in Android Bluetooth settings first. The baud selection is a project setting and must match the transmitter configuration.",11,muted()));
  }

  private void showDeviceHistory(){
    if(deviceHistoryStore==null)return;
    deviceHistoryStore.loadRecentDevices(devices->{
      if(devices.isEmpty()){toast("No Bluetooth device history yet");return;}
      java.text.SimpleDateFormat format=new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm",Locale.getDefault());
      ArrayList<String> labels=new ArrayList<>();
      for(DeviceHistoryEntity item:devices){
        String title=(item.alias==null||item.alias.trim().isEmpty())?item.name:item.alias;
        if(title==null||title.trim().isEmpty())title="Bluetooth device";
        String connected=item.lastConnectedAt>0?format.format(new Date(item.lastConnectedAt)):"Never connected";
        labels.add(title+" • "+item.address+"\n"+connected+" • "+item.baudRate+" baud • "+item.lastResult);
      }
      ListView list=new ListView(this);
      ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,labels);
      list.setAdapter(adapter);
      AlertDialog dialog=new AlertDialog.Builder(this)
        .setTitle("DEVICE HISTORY • tap to connect, hold to rename")
        .setView(list)
        .setNegativeButton(tr("Close"),null)
        .create();
      list.setOnItemClickListener((parent,view,position,id)->{
        DeviceHistoryEntity selected=devices.get(position);
        dialog.dismiss();
        lastDeviceAddress=selected.address;
        getPreferences(0).edit().putString("lastDeviceAddress",lastDeviceAddress).apply();
        connectAddress(selected.address);
      });
      list.setOnItemLongClickListener((parent,view,position,id)->{
        DeviceHistoryEntity selected=devices.get(position);
        EditText aliasInput=new EditText(this);
        aliasInput.setSingleLine(true);
        aliasInput.setHint("Device nickname");
        aliasInput.setText(selected.alias==null?"":selected.alias);
        new AlertDialog.Builder(this)
          .setTitle("DEVICE NICKNAME")
          .setView(aliasInput)
          .setPositiveButton("SAVE",(d,w)->{
            deviceHistoryStore.updateAlias(selected.address,aliasInput.getText().toString());
            toast("Device nickname saved");
            showDeviceHistory();
          })
          .setNegativeButton(tr("Close"),null)
          .show();
        return true;
      });
      dialog.show();
    });
  }
  private void terminal(){
    content.addView(heading("DATA TERMINAL"));content.addView(txt("Raw incoming and outgoing Bluetooth SPP data • one value per line",12,muted()));
    LinearLayout send=row();EditText command=new EditText(this);command.setSingleLine(true);command.setInputType( android.text.InputType.TYPE_CLASS_TEXT);command.setHint("Send command / value (e.g. a)");command.setTextColor(fg());command.setHintTextColor(muted());command.setBackground(shape(panel(),line()));pad(command,10);send.addView(command,new LinearLayout.LayoutParams(0,dp(52),1));Button sendBtn=btn("SEND");send.addView(sendBtn);sendBtn.setOnClickListener(v->{tap();String value=command.getText().toString().trim();if(value.isEmpty())return;if(!sendLine(value))return;logs.add(0,"TX  "+value);command.setText("");show("TERMINAL");});content.addView(send);
    for(String s:logs){TextView t=txt(s,13,0xff20c997);t.setPadding(dp(10),dp(7),dp(10),dp(7));t.setBackground(shape(panel(),line()));card(t);}
    Button clear=btn("CLEAR LOG");clear.setOnClickListener(v->{tap();logs.clear();show("TERMINAL");});content.addView(clear);
  }
  private void accept(int v){
    if(v<0||v>5000){toast("Value must be 0–5000");return;}
    last=v;min=Math.min(min,v);max=Math.max(max,v);
    if(matrixScanActive&&scanSessionStateMachine.isRecording()){
      int idx=activeScan.size();
      if(idx<scanRows*scanCols){
        activeScan.add(v);
        if(scanStorageWorker!=null)scanStorageWorker.addSample(v);
        boolean endOfColumn=((idx+1)%scanRows)==0;
        signalAlert(endOfColumn?500:200);
      }else if(!scanCapacityWarningShown){
        scanCapacityWarningShown=true;
        logs.add(0,"MATRIX CAPACITY REACHED • additional values ignored");
        toast("Grid is full. Increase rows/columns before the next scan.");
      }
    }
    if(!tab.equals("LIVE")){logs.add(0,String.format(Locale.US,"%tT   RX %d",new Date(),v));if(logs.size()>200)logs.remove(logs.size()-1);}
    if(tab.equals("PIN"))updatePinSignal(v);
    if((alertSound||alertVibe)&&!matrixScanActive&& !tab.equals("PIN"))signalAlert(45);
    if(tab.equals("LIVE")||tab.equals("MANUAL")||tab.equals("AUTOMATIC")||tab.equals("PIN"))requestRefresh();
  }
  private void acceptLine(String raw){
    SumerProtocol.Message message=SumerProtocol.parseLine(raw);
    switch(message.type){
      case MATRIX_MARKER:
        ScanSessionStateMachine.MarkerAction action=scanSessionStateMachine.onMarker();
        if(action==ScanSessionStateMachine.MarkerAction.STARTED){
          startMatrixScan(scanSessionStateMachine.getRecordingMode().name());
        }else if(action==ScanSessionStateMachine.MarkerAction.COMPLETED){
          finishMatrixScan();
        }else{
          addProtocolLog("IGNORED MATRIX MARKER OUTSIDE MANUAL OR ARMED AUTOMATIC SESSION");
          return;
        }
        if(tab.equals("MANUAL")||tab.equals("AUTOMATIC"))show(tab);
        return;
      case NUMBER:
        accept(message.number);
        return;
      case STATUS:
        addProtocolLog("STATUS  "+message.text);
        return;
      case OUT_OF_RANGE:
        addProtocolLog("OUT OF RANGE  "+message.text);
        return;
      case INVALID_NUMBER:
        addProtocolLog("INVALID NUMBER  "+message.text);
        return;
      case UNKNOWN:
        addProtocolLog("RX  "+message.text);
        return;
      case EMPTY:
      default:
        return;
    }
  }
  private void addProtocolLog(String entry){
    logs.add(0,entry);
    if(logs.size()>200)logs.remove(logs.size()-1);
    if(tab.equals("TERMINAL"))requestRefresh();
  }
  private void chooseDevice(){searchDevices();}
  @SuppressWarnings("MissingPermission") private void searchDevices(){
    if(Build.VERSION.SDK_INT>=31&&(checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED||checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)!=PackageManager.PERMISSION_GRANTED)){
      requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.BLUETOOTH_SCAN},BT_REQ);return;
    }
    try{
      BluetoothAdapter adapter=BluetoothAdapter.getDefaultAdapter();
      if(adapter==null){toast("Bluetooth unavailable");return;}
      if(!adapter.isEnabled()){toast("Turn on Bluetooth first");return;}
      stopDiscovery();
      discoveredDevices.clear();discoveredLabels.clear();
      for(BluetoothDevice d:adapter.getBondedDevices())addDiscovered(d,tr("PAIRED"));
      discoveredAdapter=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,discoveredLabels);
      discoveryDialog=new AlertDialog.Builder(this).setTitle(tr("Bluetooth devices — searching")).setAdapter(discoveredAdapter,(dialog,which)->{
        BluetoothDevice selected=discoveredDevices.get(which);stopDiscovery();connect(selected);
      }).setNegativeButton(tr("Close"),(dialog,which)->stopDiscovery()).create();
      discoveryDialog.setOnDismissListener(d->{stopDiscovery();});
      discoveryDialog.show();
      discoveryReceiver=new BroadcastReceiver(){@Override public void onReceive(Context context,Intent intent){
        String action=intent.getAction();
        if(BluetoothDevice.ACTION_FOUND.equals(action)){
          BluetoothDevice d=intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
          if(d!=null)addDiscovered(d,tr("FOUND"));
        }else if(BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(action)){
          if(discoveryDialog!=null&&discoveryDialog.isShowing())discoveryDialog.setTitle("Bluetooth devices — search complete");
          stopDiscoveryReceiverOnly();
        }
      }};
      IntentFilter filter=new IntentFilter();filter.addAction(BluetoothDevice.ACTION_FOUND);filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
      if(Build.VERSION.SDK_INT>=33)registerReceiver(discoveryReceiver,filter,Context.RECEIVER_EXPORTED);else registerReceiver(discoveryReceiver,filter);
      adapter.startDiscovery();toast("Searching for nearby Bluetooth devices…");
      handler.postDelayed(()->{try{if(adapter.isDiscovering())adapter.cancelDiscovery();if(discoveryDialog!=null&&discoveryDialog.isShowing())discoveryDialog.setTitle("Bluetooth devices — search complete");}catch(Exception ignored){}stopDiscoveryReceiverOnly();},12000);
    }catch(Exception e){toast(tr("Bluetooth search failed: ")+e.getMessage());}
  }
  @SuppressWarnings("MissingPermission") private void addDiscovered(BluetoothDevice d,String tag){
    try{String address=d.getAddress();for(BluetoothDevice old:discoveredDevices)if(old.getAddress().equals(address))return;discoveredDevices.add(d);String name=d.getName();discoveredLabels.add((name==null||name.isEmpty()?"Bluetooth device":name)+" • "+address+" • "+tag);if(discoveredAdapter!=null)discoveredAdapter.notifyDataSetChanged();}catch(Exception ignored){}
  }
  private void stopDiscoveryReceiverOnly(){if(discoveryReceiver!=null){try{unregisterReceiver(discoveryReceiver);}catch(Exception ignored){}discoveryReceiver=null;}}
  @SuppressWarnings("MissingPermission") private void stopDiscovery(){try{BluetoothAdapter a=BluetoothAdapter.getDefaultAdapter();if(a!=null&&a.isDiscovering())a.cancelDiscovery();}catch(Exception ignored){}stopDiscoveryReceiverOnly();}
  @SuppressWarnings("MissingPermission")
  private String safeDeviceName(BluetoothDevice dev){
    try{
      String name=dev.getName();
      return name==null||name.trim().isEmpty()?"Bluetooth device":name;
    }catch(Exception ignored){
      return "Bluetooth device";
    }
  }

  private void connect(BluetoothDevice dev){
    if(matrixScanActive)abortMatrixScan();
    final String address;
    final String name;
    try{
      address=dev.getAddress();
      name=safeDeviceName(dev);
    }catch(Exception error){
      toast("Could not read Bluetooth device information");
      return;
    }

    String previousAddress=currentDeviceAddress;
    String previousName=currentDeviceName;
    if(!previousAddress.isEmpty()&&!previousAddress.equals(address)&&deviceHistoryStore!=null){
      deviceHistoryStore.record(previousName,previousAddress,baud,"SWITCHED_DEVICE",false);
    }
    reconnectEnabled=true;
    lastDeviceAddress=address;
    currentDeviceAddress=address;
    currentDeviceName=name;
    getPreferences(0).edit().putString("lastDeviceAddress",lastDeviceAddress).apply();
    if(deviceHistoryStore!=null)deviceHistoryStore.record(name,address,baud,"CONNECTING",false);

    disconnectSocketOnly();
    status.setText(tr("● CONNECTING…"));
    final BluetoothSocket localSocket;
    try{
      localSocket=dev.createRfcommSocketToServiceRecord(UUID.fromString("00001101-0000-1000-8000-00805F9B34FB"));
      socket=localSocket;
    }catch(Exception error){
      if(deviceHistoryStore!=null)deviceHistoryStore.record(name,address,baud,"FAILED",false);
      status.setText(tr("● CONNECTION FAILED"));
      toast(error.getMessage()==null?"Connection failed":error.getMessage());
      scheduleReconnect();
      return;
    }

    reader=new Thread(()->{
      boolean connected=false;
      boolean failed=false;
      try{
        localSocket.connect();
        connected=true;
        if(socket!=localSocket){localSocket.close();return;}
        if(deviceHistoryStore!=null)deviceHistoryStore.record(name,address,baud,"CONNECTED",true);
        InputStream in=localSocket.getInputStream();
        handler.post(()->{if(socket==localSocket)status.setText(tr("● CONNECTED  •  ")+name+"  •  "+baud+" "+tr("BAUD"));});
        SumerProtocol.LineFramer framer=new SumerProtocol.LineFramer();
        SumerProtocol.LineListener lineListener=new SumerProtocol.LineListener(){
          @Override public void onLine(String value){
            handler.post(()->{if(socket==localSocket)acceptLine(value);});
          }
          @Override public void onLineTooLong(){
            handler.post(()->{if(socket==localSocket)addProtocolLog("INVALID • RECEIVED LINE EXCEEDS 128 BYTES");});
          }
        };
        byte[] chunk=new byte[256];
        int count;
        while(!Thread.currentThread().isInterrupted()&&(count=in.read(chunk))!=-1){
          if(count>0)framer.accept(chunk,0,count,lineListener);
        }
      }catch(Exception error){
        failed=true;
        if(deviceHistoryStore!=null){
          deviceHistoryStore.record(
            name,address,baud,
            connected?"CONNECTION_LOST":"FAILED",
            false
          );
        }
        handler.post(()->{
          if(socket==localSocket){
            status.setText(tr("● CONNECTION LOST"));
            toast(error.getMessage()==null?"Connection failed":error.getMessage());
          }
        });
      }finally{
        try{localSocket.close();}catch(Exception ignored){}
        if(socket==localSocket){
          socket=null;
          if(connected&&!failed&&deviceHistoryStore!=null){
            deviceHistoryStore.record(name,address,baud,"DISCONNECTED",false);
          }
          handler.post(()->{
            if(matrixScanActive)abortMatrixScan();
            if(status!=null)status.setText(tr("● CONNECTION CLOSED"));
            scheduleReconnect();
          });
        }
      }
    },"SUMER-Bluetooth-SPP");
    reader.start();
  }
  private void disconnectSocketOnly(){try{if(reader!=null)reader.interrupt();if(socket!=null)socket.close();}catch(Exception ignored){}socket=null;reader=null;}
  private void disconnect(){
    reconnectEnabled=false;
    if(matrixScanActive)abortMatrixScan();
    autoRunning=false;
    scanSessionStateMachine.disarmAutomatic();
    if(deviceHistoryStore!=null&&!currentDeviceAddress.isEmpty()){
      deviceHistoryStore.record(currentDeviceName,currentDeviceAddress,baud,"USER_DISCONNECTED",false);
    }
    disconnectSocketOnly();
    updateStatus();
  }
  private void scheduleReconnect(){if(!autoReconnect||!reconnectEnabled||lastDeviceAddress.isEmpty())return;handler.postDelayed(()->{if(reconnectEnabled&&socket==null)connectAddress(lastDeviceAddress);},5000);}
  @SuppressWarnings("MissingPermission") private void connectAddress(String address){try{BluetoothDevice d=BluetoothAdapter.getDefaultAdapter().getRemoteDevice(address);connect(d);}catch(Exception e){scheduleReconnect();}}
  private void updateStatus(){if(status!=null)status.setText("●  "+tr("DEVICE DISCONNECTED")+"     •     "+baud+" "+tr("BAUD"));}
  private void tap(){if(feedbackVibe)vibrate(18);if(feedbackSound)tone();}
  @Override protected void onResume(){super.onResume();if(!appPassword.isEmpty()&&!passwordUnlocked)handler.postDelayed(this::lockIfRequired,250);}
  @Override protected void onStop(){passwordUnlocked=false;super.onStop();}
  private void lockIfRequired(){if(appPassword.isEmpty()||passwordUnlocked)return;EditText e=new EditText(this);e.setInputType(129);e.setHint("Application password");AlertDialog d=new AlertDialog.Builder(this).setTitle("SUMER LOCK").setMessage("Enter password to continue").setView(e).setCancelable(false).setPositiveButton("UNLOCK",(a,b)->{if(appPassword.equals(e.getText().toString()))passwordUnlocked=true;else{toast("Incorrect password");lockIfRequired();}}).create();d.show();}
  private void signalAlert(int duration){if(alertVibe)vibrate(duration);if(alertSound)toneFor(duration);}
  private void toneFor(int duration){try{ToneGenerator t=new ToneGenerator(AudioManager.STREAM_NOTIFICATION,Math.max(0,Math.min(100,outputVolume)));t.startTone(ToneGenerator.TONE_PROP_BEEP,duration);handler.postDelayed(t::release,duration+80);}catch(Exception ignored){}}
  private void updatePinSignal(int value){long now=SystemClock.elapsedRealtime();if(pinCalibrationStart==0)pinCalibrationStart=now;if(now-pinCalibrationStart<2000){pinCalibrationSum+=value;pinCalibrationCount++;pinBaseline=pinCalibrationSum/pinCalibrationCount;pinFrequency=200;}else{if(Double.isNaN(pinBaseline))pinBaseline=pinCalibrationCount==0?value:pinCalibrationSum/pinCalibrationCount;double delta=value-pinBaseline;pinFrequency=Math.max(1,Math.min(400,(int)Math.round(200+delta*199/5000.0)));pinWave.add((int)Math.max(-5000,Math.min(5000,Math.round(delta))));while(pinWave.size()>120)pinWave.remove(0);if(alertVibe)vibrate(35);if(alertSound&&outputVolume>0&&now-lastPinToneAt>100){lastPinToneAt=now;playSquareTone(pinFrequency,80);}}}
  private void playSquareTone(int frequency,int durationMs){new Thread(()->{AudioTrack track=null;try{int rate=22050,count=rate*durationMs/1000;short[] pcm=new short[count];int half=Math.max(1,rate/(2*Math.max(1,frequency)));for(int i=0;i<count;i++)pcm[i]=(short)((i/half%2==0?1:-1)*3500);track=new AudioTrack(AudioManager.STREAM_MUSIC,rate,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT,count*2,AudioTrack.MODE_STATIC);track.write(pcm,0,count);track.play();Thread.sleep(durationMs+20);}catch(Exception ignored){}finally{if(track!=null)try{track.stop();track.release();}catch(Exception ignored){}}}).start();}
  private void vibrate(int ms){try{android.os.Vibrator v=(android.os.Vibrator)getSystemService(VIBRATOR_SERVICE);if(v!=null){if(Build.VERSION.SDK_INT>=26)v.vibrate(VibrationEffect.createOneShot(ms,65));else v.vibrate(ms);}}catch(Exception ignored){}}
  private void tone(){try{android.media.ToneGenerator t=new android.media.ToneGenerator(android.media.AudioManager.STREAM_SYSTEM,35);t.startTone(android.media.ToneGenerator.TONE_PROP_BEEP,45);handler.postDelayed(t::release,100);}catch(Exception ignored){}}
  private void startWelcomeExperience(){
    playWelcomeGeologyMusic();
  }
  private void playWelcomeGeologyMusic(){
    new Thread(()->{
      AudioTrack track=null;
      try{
        final int rate=22050,durationSeconds=7,total=rate*durationSeconds;
        short[] pcm=new short[total];
        double[] earthTones={55.0,73.42,82.41,110.0,146.83};
        double[] crystalTones={220.0,293.66,369.99,440.0,587.33};
        for(int i=0;i<total;i++){
          double time=i/(double)rate;
          double fadeIn=Math.min(1.0,time/0.9);
          double fadeOut=Math.min(1.0,(durationSeconds-time)/1.1);
          double envelope=Math.max(0,fadeIn*fadeOut);
          double earth=0;
          for(int k=0;k<earthTones.length;k++){
            double slow=0.92+0.08*Math.sin(2*Math.PI*(0.07+k*0.013)*time+k);
            earth+=Math.sin(2*Math.PI*earthTones[k]*time)*slow*(k<3?0.15:0.055);
          }
          double crystal=0;
          for(int k=0;k<crystalTones.length;k++){
            double start=0.65+k*1.18,dt=time-start;
            if(dt>=0&&dt<1.05){
              double bell=Math.exp(-dt*(3.0+k*0.18));
              crystal+=(Math.sin(2*Math.PI*crystalTones[k]*dt)+0.22*Math.sin(2*Math.PI*crystalTones[k]*2.01*dt))*bell*0.12;
            }
          }
          double subterranean=Math.sin(2*Math.PI*(24.0+2.0*Math.sin(time*0.8))*time)*0.055;
          double sample=(earth+crystal+subterranean)*envelope*0.72;
          pcm[i]=(short)(Math.max(-1,Math.min(1,sample))*32767);
        }
        AudioAttributes attributes=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
        AudioFormat format=new AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build();
        track=new AudioTrack.Builder().setAudioAttributes(attributes).setAudioFormat(format).setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(total*2).build();
        track.setVolume(Math.max(0,Math.min(100,outputVolume))/100f);
        int written=track.write(pcm,0,pcm.length);
        if(written>0){track.play();Thread.sleep(durationSeconds*1000L);}
      }catch(Exception ignored){}
      finally{if(track!=null)try{if(track.getPlayState()==AudioTrack.PLAYSTATE_PLAYING)track.stop();track.release();}catch(Exception ignored){}}
    },"SUMER-Geology-Welcome").start();
  }

  private boolean refreshPending=false;
  private void requestRefresh(){if(refreshPending)return;refreshPending=true;handler.postDelayed(()->{refreshPending=false;if(tab.equals("LIVE")||tab.equals("MANUAL")||tab.equals("AUTOMATIC")||tab.equals("PIN"))show(tab);},32);}
  private void startMatrixScan(String mode){
    matrixScanActive=true;
    activeScan.clear();
    lastScan.clear();
    scanCapacityWarningShown=false;
    if(scanStorageWorker!=null){
      scanStorageWorker.beginScan(
        currentDeviceName,
        currentDeviceAddress,
        mode,
        scanRows,
        scanCols,
        System.currentTimeMillis()
      );
    }
    if(!tab.equals("LIVE"))logs.add(0,"MATRIX SCAN START • "+mode);
  }

  private void finishMatrixScan(){
    if(!matrixScanActive)return;
    scanSessionStateMachine.completeScan();
    matrixScanActive=false;
    // Automatic sessions remain armed between consecutive a...a scans.
    lastScan.clear();
    lastScan.addAll(activeScan);
    activeScan.clear();
    if(scanStorageWorker!=null)scanStorageWorker.finishScan(true);
    if(!lastScan.isEmpty())saveScanToGallery();
    if(!tab.equals("LIVE"))logs.add(0,"MATRIX SCAN END • "+lastScan.size()+" values");
    scanCapacityWarningShown=false;
  }

  private void abortMatrixScan(){
    if(!matrixScanActive)return;
    scanSessionStateMachine.abortScan();
    matrixScanActive=false;
    autoRunning=false;
    lastScan.clear();
    lastScan.addAll(activeScan);
    activeScan.clear();
    if(scanStorageWorker!=null)scanStorageWorker.finishScan(false);
    if(!tab.equals("LIVE"))logs.add(0,"MATRIX SCAN INTERRUPTED • "+lastScan.size()+" values");
    scanCapacityWarningShown=false;
  }
  private int[] scanCell(int index){int col=index/scanRows,offset=index%scanRows;int row=(col%2==0)?scanRows-1-offset:offset;return new int[]{row,col};}
  private void galleryButton(){Button g=btn("OPEN SAVED SCAN GALLERY");g.setOnClickListener(v->{tap();show("GALLERY");});content.addView(g);}
  private File getProjectDirectory(){File base=getExternalFilesDir(Environment.DIRECTORY_PICTURES);File dir=base==null?new File(getFilesDir(),"scans"):new File(base,"SUMER");if(!dir.exists())dir.mkdirs();return dir;}
  private String safeProjectName(){String n=projectName==null?"SUMER":projectName.trim();n=n.replaceAll("[^\\p{L}\\p{N}_-]","_").replaceAll("_+","_");return n.isEmpty()?"SUMER":n;}
  private void saveScanToGallery(){
    try{
      File dir=getProjectDirectory();String stamp=new java.text.SimpleDateFormat("yyyyMMdd_HHmmss",Locale.US).format(new Date());String base=safeProjectName();
      Bitmap interpolation=renderInterpolationScan(lastScan,scanRows,scanCols);Bitmap basic=renderFlatScan(lastScan,scanRows,scanCols,1);Bitmap surface=renderPerspectiveScan(lastScan,scanRows,scanCols);
      Bitmap[] images={interpolation,basic,surface};String[] suffix={"_Interpolation","_Basic","_3D"};
      for(int i=0;i<images.length;i++){File png=new File(dir,base+suffix[i]+"_"+stamp+".png");try(FileOutputStream out=new FileOutputStream(png)){images[i].compress(Bitmap.CompressFormat.PNG,100,out);}images[i].recycle();}
      File csv=new File(dir,base+"_Data_"+stamp+".csv");try(FileWriter w=new FileWriter(csv)){w.write("row,column,block,value"+System.lineSeparator());for(int i=0;i<lastScan.size();i++){int[] rc=scanCell(i);w.write((rc[0]+1)+","+(rc[1]+1)+","+(i+1)+","+lastScan.get(i)+System.lineSeparator());}}
      toast("3 project images and CSV saved");
    }catch(Exception e){toast(tr("Could not save scan: ")+e.getMessage());}
  }
  private Bitmap renderInterpolationScan(ArrayList<Integer> values,int rows,int cols){int cell=120;int[] range=scanRange(values);Bitmap heat=createAiHeatmap(values,rows,cols,0,0,range[0],range[1]);Bitmap out=Bitmap.createBitmap(cols*cell,rows*cell,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(out);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);c.drawBitmap(heat,null,new RectF(0,0,out.getWidth(),out.getHeight()),p);heat.recycle();return out;}
  private int[] scanRange(ArrayList<Integer> values){int lo=5000,hi=0;for(int v:values){lo=Math.min(lo,v);hi=Math.max(hi,v);}return new int[]{lo,hi};}
  private Bitmap renderFlatScan(ArrayList<Integer> values,int rows,int cols,int mode){
    int cell=Math.max(48,Math.min(180,2048/Math.max(rows,cols)));
    Bitmap b=Bitmap.createBitmap(cols*cell,rows*cell,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.drawColor(0xff202832);
    int[] range=scanRange(values);Paint p=new Paint(3);p.setTextAlign(Paint.Align.CENTER);
    for(int i=0;i<values.size()&&i<rows*cols;i++){
      int[] rc=scanCell(i);float x=rc[1]*cell,y=rc[0]*cell;
      p.setColor(scanColor(values.get(i),range[0],range[1]));c.drawRect(x,y,x+cell,y+cell,p);
      if(mode>=1){p.setColor(0x887f929f);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(mode==1?1.2f:1.5f);c.drawRect(x+.5f,y+.5f,x+cell-.5f,y+cell-.5f,p);p.setStyle(Paint.Style.FILL);}
      if(mode==2){p.setColor(0xffffffff);p.setTextSize(Math.max(10,cell*.13f));c.drawText("#"+(i+1),x+cell/2,y+cell*.43f,p);p.setTextSize(Math.max(12,cell*.2f));c.drawText(""+values.get(i),x+cell/2,y+cell*.72f,p);}
    }
    return b;
  }
  private void drawSurfaceTriangle(Canvas canvas,Paint paint,float[] a,float[] b,float[] c,int color){
    paint.setColor(color);paint.setStyle(Paint.Style.FILL);Path path=new Path();path.moveTo(a[0],a[1]);path.lineTo(b[0],b[1]);path.lineTo(c[0],c[1]);path.close();canvas.drawPath(path,paint);
  }
  private float[] projectPoint(float x,float y,float z,float angle,float cx,float baseY,float scale,float heightScale){
    float rx=(float)(x*Math.cos(angle)-y*Math.sin(angle));float ry=(float)(x*Math.sin(angle)+y*Math.cos(angle));
    return new float[]{cx+(rx-ry)*scale*.72f,baseY+(rx+ry)*scale*.34f-z*heightScale};
  }
  private void drawPerspectiveView(Canvas canvas,ArrayList<Integer> values,int rows,int cols,float left,float top,float width,float height,float angle,int low,int high){
    float extent=Math.max(rows,cols);float scale=Math.min(width/(extent*1.55f),height/(extent*.9f));float cx=left+width/2,baseY=top+height*.76f;
    float hScale=height*.42f;Paint p=new Paint(3);
    for(int r=0;r<rows-1;r++)for(int col=0;col<cols-1;col++){
      int i00=findScanIndex(r,col,rows),i10=findScanIndex(r+1,col,rows),i01=findScanIndex(r,col+1,rows),i11=findScanIndex(r+1,col+1,rows);if(i00>=values.size()||i10>=values.size()||i01>=values.size()||i11>=values.size())continue;
      float span=Math.max(1,high-low);float z00=(scanValueAt(values,i00)-low)/span,z10=(scanValueAt(values,i10)-low)/span,z01=(scanValueAt(values,i01)-low)/span,z11=(scanValueAt(values,i11)-low)/span;
      float[] a=projectPoint(col,r,z00,angle,cx,baseY,scale,hScale),bb=projectPoint(col,r+1,z10,angle,cx,baseY,scale,hScale),cc=projectPoint(col+1,r,z01,angle,cx,baseY,scale,hScale),dd=projectPoint(col+1,r+1,z11,angle,cx,baseY,scale,hScale);
      int v=(scanValueAt(values,i00)+scanValueAt(values,i10)+scanValueAt(values,i01)+scanValueAt(values,i11))/4;int color=scanColor(v,low,high);
      drawSurfaceTriangle(canvas,p,a,bb,cc,color);drawSurfaceTriangle(canvas,p,bb,dd,cc,color);
      p.setColor(0x668899aa);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1);Path outline=new Path();outline.moveTo(a[0],a[1]);outline.lineTo(bb[0],bb[1]);outline.lineTo(dd[0],dd[1]);outline.lineTo(cc[0],cc[1]);outline.close();canvas.drawPath(outline,p);p.setStyle(Paint.Style.FILL);
    }
  }
  private int findScanIndex(int row,int col,int rows){return col*rows+((col%2==0)?rows-1-row:row);}
  private int scanValueAt(ArrayList<Integer> values,int index){return index>=0&&index<values.size()?values.get(index):0;}
  private Bitmap renderPerspectiveScan(ArrayList<Integer> values,int rows,int cols){
    int panelW=700,panelH=540;Bitmap b=Bitmap.createBitmap(panelW*3,panelH,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.drawColor(0xff202832);
    int[] range=scanRange(values);Paint p=new Paint(3);p.setColor(0xfff2f7ff);p.setTextSize(28);p.setTextAlign(Paint.Align.CENTER);
    String[] names={tr("SURFACE VIEW"),tr("SIDE VIEW"),tr("PERSPECTIVE")};double[] angles={0.08,1.48,0.78};
    for(int i=0;i<3;i++){float left=i*panelW;c.drawText(names[i],left+panelW/2,38,p);drawPerspectiveView(c,values,rows,cols,left+10,50,panelW-20,panelH-60,(float)angles[i],range[0],range[1]);if(i>0){p.setColor(0xff65717d);p.setStrokeWidth(2);c.drawLine(left,0,left,panelH,p);p.setColor(0xfff2f7ff);}}
    return b;
  }
  private void gallery(){content.addView(heading("SAVED SCAN GALLERY"));content.addView(txt("Completed matrix scans are saved on this phone. Select EXPORT to copy an image to the device gallery.",12,muted()));File dir=getProjectDirectory();TextView path=txt(tr("PROJECT FOLDER: ")+dir.getAbsolutePath(),10,muted());path.setTextIsSelectable(true);content.addView(path);File[] files=dir.listFiles((d,n)->n.endsWith(".png"));galleryFiles.clear();if(files!=null){Arrays.sort(files,(a,b)->Long.compare(b.lastModified(),a.lastModified()));galleryFiles.addAll(Arrays.asList(files));}if(galleryFiles.isEmpty()){content.addView(txt("No saved scans yet.",14,muted()));return;}for(File f:galleryFiles){LinearLayout box=col();box.setPadding(dp(10),dp(10),dp(10),dp(10));box.setBackground(shape(panel(),line()));TextView name=txt(f.getName(),12,fg());box.addView(name);ImageView image=new ImageView(this);Bitmap bm=BitmapFactory.decodeFile(f.getAbsolutePath());image.setImageBitmap(bm);image.setAdjustViewBounds(true);box.addView(image,new LinearLayout.LayoutParams(-1,dp(210)));Button export=btn("EXPORT IMAGE TO PHONE GALLERY");export.setOnClickListener(v->{tap();exportImage(f);});box.addView(export);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(12);content.addView(box,p);}}
  private void exportImage(File file){try{ContentValues values=new ContentValues();values.put(MediaStore.Images.Media.DISPLAY_NAME,file.getName());values.put(MediaStore.Images.Media.MIME_TYPE,"image/png");if(Build.VERSION.SDK_INT>=29)values.put(MediaStore.Images.Media.RELATIVE_PATH,Environment.DIRECTORY_PICTURES+"/SUMER");Uri uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);if(uri==null)throw new IOException("MediaStore unavailable");try(InputStream in=new FileInputStream(file);OutputStream out=getContentResolver().openOutputStream(uri)){byte[] buf=new byte[8192];int n;while((n=in.read(buf))>0)out.write(buf,0,n);}toast("Image exported to Pictures/SUMER");}catch(Exception e){toast(tr("Export failed: ")+e.getMessage());}}
  private ArrayList<String> pinRecords(){ArrayList<String> out=new ArrayList<>();String raw=getPreferences(0).getString("pinRecords","");if(!raw.isEmpty())out.addAll(Arrays.asList(raw.split("\\n")));return out;}
  private String joinLines(ArrayList<String> lines){StringBuilder b=new StringBuilder();for(String line:lines){if(b.length()>0)b.append((char)10);b.append(line.replace((char)10,' '));}return b.toString();}
  private boolean sendLine(String value){try{if(socket==null||!socket.isConnected()){toast("Device is not connected");return false;}byte[] frame=SumerProtocol.encodeLine(value);OutputStream out=socket.getOutputStream();out.write(frame);out.flush();return true;}catch(Exception e){toast(tr("Send failed: ")+e.getMessage());return false;}}

  private void toast(String s){Toast.makeText(this,tr(s),Toast.LENGTH_SHORT).show();}
  private String tr(String s){int i=language.equals("fa")?1:language.equals("ar")?2:language.equals("ru")?3:language.equals("tr")?4:language.equals("de")?5:0;String[] exact=TRANSLATIONS.get(s);if(exact!=null)return exact[i];String out=s;ArrayList<String> keys=new ArrayList<>(TRANSLATIONS.keySet());Collections.sort(keys,(x,y)->Integer.compare(y.length(),x.length()));for(String key:keys)if(key.length()>=4)out=out.replace(key,TRANSLATIONS.get(key)[i]);return out;}
  private static final HashMap<String,String[]> TRANSLATIONS=new HashMap<>();
  private static void addT(String en,String fa,String ar,String ru,String tr,String de){TRANSLATIONS.put(en,new String[]{en,fa,ar,ru,tr,de});}
  static {
    addT("SETTINGS","تنظیمات","الإعدادات","Настройки","Ayarlar","Einstellungen");
    addT("APPEARANCE","ظاهر","المظهر","Внешний вид","Görünüm","Darstellung");
    addT("Dark","تیره","داكن","Тёмная","Koyu","Dunkel");addT("Light","روشن","فاتح","Светлая","Açık","Hell");
    addT("Accent colour","رنگ تأکیدی","لون التمييز","Цвет акцента","Vurgu rengi","Akzentfarbe");
    addT("Ice blue","آبی یخی","أزرق جليدي","Ледяной синий","Buz mavisi","Eisblau");addT("Violet","بنفش","بنفسجي","Фиолетовый","Mor","Violett");addT("Emerald","زمردی","زمردي","Изумрудный","Zümrüt","Smaragd");addT("Amber","کهربایی","كهرماني","Янтарный","Kehribar","Bernstein");addT("Rose","رز","وردي","Розовый","Gül","Rosa");
    addT("TOUCH FEEDBACK","بازخورد لمسی","استجابة اللمس","Отклик касания","Dokunma geri bildirimi","Berührungsfeedback");addT("Feedback","بازخورد","الاستجابة","Отклик","Geri bildirim","Feedback");
    addT("Sound","صدا","صوت","Звук","Ses","Ton");addT("Vibration","لرزش","اهتزاز","Вибрация","Titreşim","Vibration");addT("Both","هر دو","كلاهما","Оба","İkisi","Beides");addT("None","هیچ‌کدام","لا شيء","Нет","Hiçbiri","Keine");
    addT("SIGNAL ALERTS  •  MANUAL","هشدار سیگنال • دستی","تنبيهات الإشارة • يدوي","Сигналы • вручную","Sinyal uyarıları • manuel","Signalalarme • manuell");addT("Alert output","خروجی هشدار","مخرج التنبيه","Выход сигнала","Uyarı çıkışı","Signalausgabe");addT("Speaker","بلندگو","مكبر الصوت","Динамик","Hoparlör","Lautsprecher");
    addT("CONNECTION","اتصال","الاتصال","Подключение","Bağlantı","Verbindung");addT("Baud rate","نرخ باد","معدل البود","Скорость передачи","Baud hızı","Baudrate");addT("Automatic reconnect","اتصال مجدد خودکار","إعادة الاتصال تلقائيًا","Автоподключение","Otomatik yeniden bağlan","Automatische Wiederverbindung");addT("On","روشن","تشغيل","Вкл.","Açık","Ein");addT("Off","خاموش","إيقاف","Выкл.","Kapalı","Aus");
    addT("LANGUAGE","زبان","اللغة","Язык","Dil","Sprache");addT("Language","زبان","اللغة","Язык","Dil","Sprache");addT("English (US)","انگلیسی (آمریکا)","الإنجليزية (الولايات المتحدة)","Английский (США)","İngilizce (ABD)","Englisch (USA)");addT("Persian","فارسی","الفارسية","Персидский","Farsça","Persisch");addT("Arabic","عربی","العربية","Арабский","Arapça","Arabisch");addT("Russian","روسی","الروسية","Русский","Rusça","Russisch");addT("Turkish","ترکی","التركية","Турецкий","Türkçe","Türkisch");addT("German","آلمانی","الألمانية","Немецкий","Almanca","Deutsch");
    addT("HOME","خانه","الرئيسية","Главная","Ana sayfa","Startseite");addT("LIVE","زنده","مباشر","В реальном времени","Canlı","Live");addT("PIN","نقطه‌ای","نقطة","Точка","Nokta","Punkt");addT("AUTOMATIC","خودکار","تلقائي","Автоматически","Otomatik","Automatisch");addT("MANUAL","دستی","يدوي","Вручную","Manuel","Manuell");addT("PROJECTS","پروژه‌ها","المشاريع","Проекты","Projeler","Projekte");
    addT("MAGNETOMETRIC SURVEY","پیمایش مغناطیس‌سنجی","المسح المغناطيسي","Магнитометрическая съёмка","Manyetometrik tarama","Magnetometrische Vermessung");addT("Single-channel acquisition workspace","محیط دریافت تک‌کاناله","واجهة جمع بيانات أحادية القناة","Одноканальная среда сбора","Tek kanallı veri toplama alanı","Einkanals-Erfassungsbereich");addT("DEVICE CONNECTION","اتصال دستگاه","اتصال الجهاز","Подключение устройства","Cihaz bağlantısı","Geräteverbindung");addT("CONNECT  ›","اتصال  ›","اتصال  ›","ПОДКЛЮЧИТЬ  ›","BAĞLAN  ›","VERBINDEN  ›");addT("Real-time view","نمای زنده","عرض مباشر","Просмотр в реальном времени","Gerçek zamanlı görünüm","Echtzeitansicht");addT("Point survey","پیمایش نقطه‌ای","مسح نقطي","Точечное сканирование","Nokta taraması","Punktmessung");addT("Automatic scan","اسکن خودکار","مسح تلقائي","Автосканирование","Otomatik tarama","Automatischer Scan");addT("Manual survey","پیمایش دستی","مسح يدوي","Ручное сканирование","Manuel tarama","Manuelle Messung");addT("Saved scan projects","پروژه‌های ذخیره‌شده","مشاريع المسح المحفوظة","Сохранённые проекты сканирования","Kaydedilmiş tarama projeleri","Gespeicherte Scanprojekte");
    addT("Basic","پایه","أساسي","Базовый","Temel","Basis");addT("Interpolation","درون‌یابی","الاستيفاء","Интерполяция","Enterpolasyon","Interpolation");addT("VIEW MODE: ","حالت نمایش: ","وضع العرض: ","Режим просмотра: ","Görüntüleme modu: ","Anzeigemodus: ");addT("TAP TO SWITCH","برای تغییر لمس کنید","اضغط للتبديل","Нажмите для переключения","Değiştirmek için dokunun","Zum Wechseln tippen");addT("INTERPOLATION • WAITING FOR DATA","درون‌یابی • در انتظار داده","الاستيفاء • في انتظار البيانات","Интерполяция • ожидание данных","Enterpolasyon • veri bekleniyor","Interpolation • warte auf Daten");
    addT("SCAN GRID","شبکه اسکن","شبكة المسح","Сетка сканирования","Tarama ızgarası","Scanraster");addT("Rows","سطر","صفوف","Строки","Satır","Zeilen");addT("Columns","ستون","أعمدة","Столбцы","Sütun","Spalten");addT("Project name","نام پروژه","اسم المشروع","Название проекта","Proje adı","Projektname");addT("APPLY ROWS / COLUMNS","اعمال سطر / ستون","تطبيق الصفوف / الأعمدة","Применить строки / столбцы","Satır / sütunları uygula","Zeilen / Spalten anwenden");addT("GENERATE 3D SURFACE","تولید سطح سه‌بعدی","إنشاء سطح ثلاثي الأبعاد","Создать 3D-поверхность","3B yüzey oluştur","3D-Oberfläche erzeugen");addT("3D SURFACE PREVIEW","پیش‌نمایش سطح سه‌بعدی","معاينة السطح ثلاثي الأبعاد","Предпросмотр 3D-поверхности","3B yüzey önizlemesi","3D-Oberflächenvorschau");addT("CLOSE","بستن","إغلاق","Закрыть","Kapat","Schließen");
    addT("SAVED SCAN GALLERY","گالری پروژه‌ها","معرض عمليات المسح","Галерея сканирований","Tarama galerisi","Scan-Galerie");addT("Completed matrix scans are saved on this phone. Select EXPORT to copy an image to the device gallery.","اسکن‌های تکمیل‌شده در پوشه پروژه‌های گوشی ذخیره می‌شوند.","يتم حفظ عمليات المسح المكتملة على الهاتف. اختر تصدير لنسخ الصورة إلى المعرض.","Завершённые сканирования сохраняются на телефоне. Выберите экспорт для копирования в галерею.","Tamamlanan taramalar telefona kaydedilir. Görseli galeriye kopyalamak için DIŞA AKTAR seçeneğini seçin.","Abgeschlossene Scans werden auf diesem Telefon gespeichert. Wählen Sie EXPORT, um ein Bild in die Galerie zu kopieren.");addT("No saved scans yet.","هنوز اسکن ذخیره‌شده‌ای وجود ندارد.","لا توجد عمليات مسح محفوظة بعد.","Сохранённых сканирований пока нет.","Henüz kaydedilmiş tarama yok.","Noch keine Scans gespeichert.");addT("EXPORT IMAGE TO PHONE GALLERY","خروجی تصویر به گالری گوشی","تصدير الصورة إلى معرض الهاتف","Экспортировать изображение в галерею","Görüntüyü telefon galerisine aktar","Bild in Telefongalerie exportieren");
    addT("MANUAL SURVEY","پیمایش دستی","المسح اليدوي","Ручное сканирование","Manuel tarama","Manuelle Vermessung");addT("AUTOMATIC SURVEY","پیمایش خودکار","المسح التلقائي","Автоматическое сканирование","Otomatik tarama","Automatische Vermessung");addT("SCAN COLOUR MAP","نقشه رنگی اسکن","خريطة ألوان المسح","Цветовая карта сканирования","Tarama renk haritası","Scan-Farbkarte");addT("MIN","کمینه","الأدنى","МИН","En az","MIN");addT("MAX","بیشینه","الأعلى","МАКС","En çok","MAX");addT("CURRENT","جاری","الحالي","ТЕКУЩЕЕ","Geçerli","AKTUELL");
    addT("START TEST SCAN","شروع اسکن آزمایشی","بدء مسح تجريبي","Начать тестовое сканирование","Test taramasını başlat","Testscan starten");addT("INJECT TEST DATA","ورود داده آزمایشی","إدخال بيانات الاختبار","Ввести тестовые данные","Test verisi gir","Testdaten eingeben");addT("MANUAL TEST DATA INPUT","ورود دستی داده آزمایشی","إدخال بيانات اختبار يدوي","Ручной ввод тестовых данных","Manuel test verisi girişi","Manuelle Testdateneingabe");addT("MANUAL TEST DATA RECEIVER","دریافت دستی داده آزمایشی","مستقبل بيانات الاختبار اليدوي","Приём тестовых данных","Manuel test verisi alıcısı","Manueller Testdatenempfang");addT("Enter a test reading (0–5000) as if it arrived from the scanner.","یک مقدار آزمایشی (۰ تا ۵۰۰۰) وارد کنید.","أدخل قراءة اختبار (0–5000) كما لو وصلت من الماسح.","Введите тестовое значение (0–5000), как если бы оно поступило со сканера.","Tarayıcıdan gelmiş gibi bir test değeri (0–5000) girin.","Geben Sie einen Testwert (0–5000) ein, als käme er vom Scanner.");addT("Received value","مقدار دریافتی","القيمة المستلمة","Полученное значение","Alınan değer","Empfangener Wert");
    addT("START SESSION","شروع نشست","بدء الجلسة","Начать сеанс","Oturumu başlat","Sitzung starten");addT("STOP SESSION","توقف نشست","إيقاف الجلسة","Остановить сеанс","Oturumu durdur","Sitzung stoppen");addT("READY","آماده","جاهز","Готово","Hazır","Bereit");addT("ACQUISITION ACTIVE","دریافت فعال","جمع البيانات نشط","Сбор данных активен","Veri alımı etkin","Datenerfassung aktiv");addT("OPEN SAVED SCAN GALLERY","باز کردن پروژه‌ها","فتح المشاريع المحفوظة","Открыть сохранённые проекты","Kayıtlı projeleri aç","Gespeicherte Projekte öffnen");addT("PROJECT FOLDER: ","پوشه پروژه: ","مجلد المشروع: ","Папка проекта: ","Proje klasörü: ","Projektordner: ");
    addT("SERIAL REGISTRATION","ثبت شماره سریال","تسجيل الرقم التسلسلي","Регистрация серийного номера","Seri numarası kaydı","Seriennummernregistrierung");
    addT("Enter your personal activation code to unlock SUMER.","برای فعال‌سازی SUMER کد اختصاصی خود را وارد کنید.","أدخل رمز التفعيل الشخصي لفتح SUMER.","Введите персональный код активации для разблокировки SUMER.","SUMER'i etkinleştirmek için kişisel aktivasyon kodunuzu girin.","Geben Sie Ihren persönlichen Aktivierungscode ein, um SUMER freizuschalten.");
    addT("Enter 8-digit serial number","شماره سریال ۸ رقمی را وارد کنید","أدخل الرقم التسلسلي المكوّن من 8 أرقام","Введите 8-значный серийный номер","8 haneli seri numarasını girin","8-stellige Seriennummer eingeben");
    addT("One-time product registration. Enter the supplied SUMER serial number.","ثبت یک‌باره محصول. شماره سریال ارائه‌شده SUMER را وارد کنید.","تسجيل المنتج لمرة واحدة. أدخل الرقم التسلسلي المرفق مع SUMER.","Однократная регистрация продукта. Введите серийный номер SUMER.","Tek seferlik ürün kaydı. Size verilen SUMER seri numarasını girin.","Einmalige Produktregistrierung. Geben Sie die bereitgestellte SUMER-Seriennummer ein.");
    addT("ACTIVATE  →","فعال‌سازی  ←","تفعيل  ←","АКТИВИРОВАТЬ  →","ETKİNLEŞTİR  →","AKTIVIEREN  →");addT("Invalid serial format. Please check the code.","قالب شماره سریال نادرست است. کد را بررسی کنید.","تنسيق الرقم التسلسلي غير صحيح. تحقق من الرمز.","Неверный формат серийного номера. Проверьте код.","Seri numarası biçimi hatalı. Kodu kontrol edin.","Ungültiges Seriennummernformat. Bitte prüfen Sie den Code.");
    addT("DEVICE","دستگاه","الجهاز","Устройство","Cihaz","Gerät");addT("TERMINAL","پایانه داده","طرفية البيانات","Терминал данных","Veri terminali","Datenterminal");
    addT("LIVE MONITOR","پایش زنده","مراقبة مباشرة","Монитор реального времени","Canlı izleme","Live-Monitor");addT("One live block • previous frame is replaced","یک بلوک زنده • تصویر قبلی با تصویر جدید جایگزین می‌شود","كتلة مباشرة واحدة • يتم استبدال الإطار السابق","Один блок • предыдущий кадр заменяется новым","Tek canlı blok • önceki kare yenisiyle değiştirilir","Ein Live-Block • vorheriges Bild wird ersetzt");addT("WAITING FOR DATA","در انتظار داده","في انتظار البيانات","Ожидание данных","Veri bekleniyor","Warte auf Daten");addT("CLEAR LIVE MIN / MAX","پاک‌کردن کمینه و بیشینه زنده","مسح الحد الأدنى والأقصى المباشر","Сброс текущих минимума и максимума","Canlı minimum / maksimumu temizle","Live-Minimum / -Maximum löschen");
    addT("Zigzag matrix survey • starts at bottom-left and proceeds column by column.","پیمایش ماتریسی زیگزاگ • شروع از پایین چپ و حرکت ستون‌به‌ستون.","مسح مصفوفي متعرج • يبدأ من أسفل اليسار ويتقدم عمودًا بعد عمود.","Зигзагообразное сканирование матрицы • от нижнего левого угла по столбцам.","Zikzak matris taraması • sol alttan başlar ve sütun sütun ilerler.","Zickzack-Matrixscan • beginnt unten links und läuft spaltenweise.");
    addT("Grid set to ","شبکه روی ","تم ضبط الشبكة على ","Сетка установлена: ","Izgara şu şekilde ayarlandı: ","Raster eingestellt auf ");addT("Rows and columns must be 1–50","تعداد سطر و ستون باید بین ۱ تا ۵۰ باشد","يجب أن يكون عدد الصفوف والأعمدة بين 1 و50","Количество строк и столбцов должно быть от 1 до 50","Satır ve sütun sayısı 1–50 arasında olmalıdır","Zeilen und Spalten müssen zwischen 1 und 50 liegen");
    addT("ACTIVE GRID","شبکه فعال","الشبكة النشطة","Активная сетка","Etkin ızgara","Aktives Raster");addT("CELLS","خانه","خلايا","Ячейки","Hücre","Zellen");addT("VALUES","مقدار","قيم","Значения","Değer","Werte");addT("GRID","شبکه","شبكة","Сетка","Izgara","Raster");addT("ZIGZAG FROM BOTTOM-LEFT","زیگزاگ از پایین چپ","متعرج من أسفل اليسار","Зигзаг от нижнего левого угла","Sol alttan zikzak","Zickzack von unten links");
    addT("FINISH TEST SCAN","پایان اسکن آزمایشی","إنهاء المسح التجريبي","Завершить тестовое сканирование","Test taramasını bitir","Testscan beenden");addT("Test scan started. Enter values in zigzag order.","اسکن آزمایشی شروع شد. مقادیر را به ترتیب زیگزاگ وارد کنید.","بدأ المسح التجريبي. أدخل القيم بترتيب متعرج.","Тестовое сканирование начато. Введите значения в зигзагообразном порядке.","Test taraması başladı. Değerleri zikzak sırasıyla girin.","Testscan gestartet. Geben Sie Werte in Zickzack-Reihenfolge ein.");
    addT("Test value received: ","مقدار آزمایشی دریافت شد: ","تم استلام قيمة الاختبار: ","Получено тестовое значение: ","Test değeri alındı: ","Testwert empfangen: ");addT("Enter an integer from 0 to 5000","یک عدد صحیح بین ۰ تا ۵۰۰۰ وارد کنید","أدخل عددًا صحيحًا من 0 إلى 5000","Введите целое число от 0 до 5000","0 ile 5000 arasında bir tam sayı girin","Geben Sie eine ganze Zahl von 0 bis 5000 ein");
    addT("Automatic acquisition • zigzag path from the bottom-left corner.","دریافت خودکار • مسیر زیگزاگ از گوشه پایین چپ.","جمع تلقائي • مسار متعرج من الزاوية السفلية اليسرى.","Автоматический сбор • зигзагообразный путь от нижнего левого угла.","Otomatik veri alımı • sol alt köşeden zikzak yol.","Automatische Erfassung • Zickzackpfad ab der linken unteren Ecke.");
    addT("Automatic session ready — waiting for scan marker","نشست خودکار آماده است — در انتظار نشانگر اسکن","الجلسة التلقائية جاهزة — في انتظار علامة المسح","Автоматический сеанс готов — ожидание маркера сканирования","Otomatik oturum hazır — tarama işareti bekleniyor","Automatische Sitzung bereit — warte auf Scanmarker");addT("Automatic scan session stopped","نشست اسکن خودکار متوقف شد","تم إيقاف جلسة المسح التلقائي","Сеанс автоматического сканирования остановлен","Otomatik tarama oturumu durduruldu","Automatischer Scanvorgang gestoppt");
    addT("Test values enter the same display pipeline; no synthetic readings are generated automatically.","داده‌های آزمایشی از همان مسیر نمایش عبور می‌کنند؛ مقدار ساختگی به‌صورت خودکار تولید نمی‌شود.","تدخل قيم الاختبار مسار العرض نفسه؛ ولا يتم إنشاء قراءات اصطناعية تلقائيًا.","Тестовые значения проходят тот же конвейер отображения; искусственные показания автоматически не создаются.","Test değerleri aynı görüntüleme hattına girer; otomatik olarak yapay ölçüm üretilmez.","Testwerte durchlaufen dieselbe Anzeigeverarbeitung; es werden keine synthetischen Messwerte erzeugt.");
    addT("PIN POINT SURVEY","پیمایش نقطه‌ای","مسح النقاط","Точечное сканирование","Nokta taraması","Punktmessung");addT("First 2 seconds establish the baseline. The sine trace and square-wave tone respond to deviations.","دو ثانیه نخست خط پایه را تعیین می‌کند. نمودار سینوسی و صدای مربعی به انحراف‌ها واکنش نشان می‌دهند.","تحدد أول ثانيتين خط الأساس. يستجيب المسار الجيبي والنغمة المربعة للانحرافات.","Первые 2 секунды задают базовый уровень. Синусоидальная кривая и прямоугольный тон реагируют на отклонения.","İlk 2 saniye referans seviyesini belirler. Sinüs izi ve kare dalga tonu sapmalara tepki verir.","Die ersten 2 Sekunden legen die Basis fest. Sinuskurve und Rechteckton reagieren auf Abweichungen.");
    addT("Point name / ID","نام نقطه / شناسه","اسم النقطة / المعرّف","Имя точки / ID","Nokta adı / Kimlik","Punktname / ID");addT("SAVE CURRENT VALUE AS POINT","ذخیره مقدار فعلی به‌عنوان نقطه","حفظ القيمة الحالية كنقطة","Сохранить текущее значение как точку","Geçerli değeri nokta olarak kaydet","Aktuellen Wert als Punkt speichern");addT("No measurement received yet","هنوز اندازه‌گیری دریافت نشده است","لم يتم استلام أي قياس بعد","Измерения ещё не получены","Henüz ölçüm alınmadı","Noch keine Messung empfangen");addT("Point saved permanently","نقطه به‌طور دائمی ذخیره شد","تم حفظ النقطة بشكل دائم","Точка сохранена","Nokta kalıcı olarak kaydedildi","Punkt dauerhaft gespeichert");addT("SAVED POINTS","نقاط ذخیره‌شده","النقاط المحفوظة","Сохранённые точки","Kaydedilen noktalar","Gespeicherte Punkte");
    addT("SCAN GRAPH","نمودار اسکن","مخطط المسح","График сканирования","Tarama grafiği","Scan-Diagramm");addT("LOW","کم","منخفض","НИЗКО","Düşük","NIEDRIG");addT("HIGH","زیاد","مرتفع","ВЫСОКО","Yüksek","HOCH");addT("At least four measured points are needed for a 3D surface","برای ساخت سطح سه‌بعدی حداقل چهار نقطه اندازه‌گیری‌شده لازم است","يلزم وجود أربع نقاط مقاسة على الأقل لإنشاء سطح ثلاثي الأبعاد","Для построения 3D-поверхности нужно не менее четырёх измеренных точек","3B yüzey için en az dört ölçülmüş nokta gerekir","Für eine 3D-Oberfläche sind mindestens vier Messpunkte erforderlich");
    addT("Bluetooth Classic / SPP • paired devices","بلوتوث کلاسیک / SPP • دستگاه‌های جفت‌شده","بلوتوث كلاسيكي / SPP • الأجهزة المقترنة","Bluetooth Classic / SPP • сопряжённые устройства","Bluetooth Classic / SPP • eşleştirilmiş cihazlar","Bluetooth Classic / SPP • gekoppelte Geräte");addT("SEARCH / SELECT BLUETOOTH DEVICE","جست‌وجو / انتخاب دستگاه بلوتوث","بحث / اختيار جهاز بلوتوث","Поиск / выбор Bluetooth-устройства","Bluetooth cihazı ara / seç","Bluetooth-Gerät suchen / auswählen");addT("DISCONNECT","قطع اتصال","قطع الاتصال","Отключить","Bağlantıyı kes","Trennen");addT("Pair the scanner in Android Bluetooth settings first. The baud selection is a project setting and must match the transmitter configuration.","ابتدا اسکنر را در تنظیمات بلوتوث اندروید جفت کنید. نرخ باد باید با فرستنده یکسان باشد.","قم أولاً بإقران الماسح في إعدادات بلوتوث Android. يجب أن يتطابق معدل البود مع إعدادات المرسل.","Сначала сопрягите сканер в настройках Bluetooth Android. Скорость передачи должна соответствовать передатчику.","Önce tarayıcıyı Android Bluetooth ayarlarında eşleştirin. Baud hızı verici ayarıyla eşleşmelidir.","Koppeln Sie den Scanner zuerst in den Android-Bluetooth-Einstellungen. Die Baudrate muss zur Sendereinstellung passen.");
    addT("DATA TERMINAL","پایانه داده","طرفية البيانات","Терминал данных","Veri terminali","Datenterminal");addT("Raw incoming and outgoing Bluetooth SPP data • one value per line","داده خام ورودی و خروجی بلوتوث SPP • هر خط یک مقدار","بيانات Bluetooth SPP الخام الواردة والصادرة • قيمة واحدة في كل سطر","Сырые входящие и исходящие данные Bluetooth SPP • одно значение в строке","Ham Bluetooth SPP giriş / çıkış verisi • her satırda bir değer","Rohe Bluetooth-SPP-Ein- und Ausgabedaten • ein Wert pro Zeile");addT("Send command / value (e.g. a)","ارسال فرمان / مقدار (مثلاً a)","إرسال أمر / قيمة (مثل a)","Отправить команду / значение (например, a)","Komut / değer gönder (örn. a)","Befehl / Wert senden (z. B. a)");addT("SEND","ارسال","إرسال","Отправить","Gönder","Senden");addT("CLEAR LOG","پاک‌کردن گزارش","مسح السجل","Очистить журнал","Günlüğü temizle","Protokoll löschen");
    addT("Bluetooth unavailable","بلوتوث در دسترس نیست","البلوتوث غير متاح","Bluetooth недоступен","Bluetooth kullanılamıyor","Bluetooth nicht verfügbar");addT("Turn on Bluetooth first","ابتدا بلوتوث را روشن کنید","قم بتشغيل Bluetooth أولاً","Сначала включите Bluetooth","Önce Bluetooth'u açın","Schalten Sie zuerst Bluetooth ein");addT("Bluetooth devices — searching","دستگاه‌های بلوتوث — در حال جست‌وجو","أجهزة Bluetooth — جارٍ البحث","Bluetooth-устройства — поиск","Bluetooth cihazları — aranıyor","Bluetooth-Geräte — Suche");addT("Bluetooth devices — search complete","دستگاه‌های بلوتوث — جست‌وجو پایان یافت","أجهزة Bluetooth — اكتمل البحث","Bluetooth-устройства — поиск завершён","Bluetooth cihazları — arama tamamlandı","Bluetooth-Geräte — Suche abgeschlossen");addT("Close","بستن","إغلاق","Закрыть","Kapat","Schließen");addT("Searching for nearby Bluetooth devices…","در حال جست‌وجوی دستگاه‌های بلوتوث اطراف…","جارٍ البحث عن أجهزة Bluetooth القريبة…","Поиск ближайших Bluetooth-устройств…","Yakındaki Bluetooth cihazları aranıyor…","Suche nach Bluetooth-Geräten in der Nähe…");addT("Bluetooth search failed: ","جست‌وجوی بلوتوث ناموفق بود: ","فشل البحث عن Bluetooth: ","Не удалось выполнить поиск Bluetooth: ","Bluetooth araması başarısız: ","Bluetooth-Suche fehlgeschlagen: ");
    addT("Bluetooth device","دستگاه بلوتوث","جهاز Bluetooth","Bluetooth-устройство","Bluetooth cihazı","Bluetooth-Gerät");addT("● CONNECTING…","● در حال اتصال…","● جارٍ الاتصال…","● Подключение…","● Bağlanıyor…","● Verbindung wird hergestellt…");addT("● CONNECTION FAILED","● اتصال ناموفق","● فشل الاتصال","● Ошибка подключения","● Bağlantı başarısız","● Verbindung fehlgeschlagen");addT("Connection failed","اتصال ناموفق بود","فشل الاتصال","Не удалось подключиться","Bağlantı başarısız","Verbindung fehlgeschlagen");addT("● CONNECTION LOST","● اتصال قطع شد","● فُقد الاتصال","● Соединение потеряно","● Bağlantı koptu","● Verbindung verloren");addT("● CONNECTION CLOSED","● اتصال بسته شد","● تم إغلاق الاتصال","● Соединение закрыто","● Bağlantı kapandı","● Verbindung geschlossen");
    addT("Device is not connected","دستگاه متصل نیست","الجهاز غير متصل","Устройство не подключено","Cihaz bağlı değil","Gerät ist nicht verbunden");addT("Value must be 0–5000","مقدار باید بین ۰ تا ۵۰۰۰ باشد","يجب أن تكون القيمة بين 0 و5000","Значение должно быть от 0 до 5000","Değer 0–5000 arasında olmalıdır","Der Wert muss zwischen 0 und 5000 liegen");addT("Image exported to Pictures/SUMER","تصویر در Pictures/SUMER ذخیره شد","تم تصدير الصورة إلى Pictures/SUMER","Изображение экспортировано в Pictures/SUMER","Görüntü Pictures/SUMER klasörüne aktarıldı","Bild nach Pictures/SUMER exportiert");addT("3 project images and CSV saved","سه تصویر پروژه و فایل CSV ذخیره شد","تم حفظ ثلاث صور للمشروع وملف CSV","Сохранены три изображения проекта и CSV","Üç proje görseli ve CSV kaydedildi","Drei Projektbilder und CSV gespeichert");addT("Could not save scan: ","ذخیره اسکن ممکن نشد: ","تعذر حفظ المسح: ","Не удалось сохранить сканирование: ","Tarama kaydedilemedi: ","Scan konnte nicht gespeichert werden: ");
    addT("OPEN DATA TERMINAL  →","باز کردن پایانه داده  ←","فتح طرفية البيانات  ←","Открыть терминал данных  →","Veri terminalini aç  →","Datenterminal öffnen  →");
    addT("DEVICE DISCONNECTED","دستگاه قطع است","الجهاز غير متصل","Устройство отключено","Cihaz bağlı değil","Gerät getrennt");addT("BAUD","باد","بود","бод","baud","Baud");
    addT("● CONNECTED  •  ","● متصل  •  ","● متصل  •  ","● Подключено  •  ","● Bağlandı  •  ","● Verbunden  •  ");addT("● CONNECTION CLOSED","● اتصال بسته شد","● تم إغلاق الاتصال","● Соединение закрыто","● Bağlantı kapandı","● Verbindung geschlossen");
    addT("MATRIX SCAN START","شروع اسکن ماتریسی","بدء المسح المصفوفي","Начало сканирования матрицы","Matris taraması başladı","Matrixscan gestartet");addT("MATRIX SCAN END • ","پایان اسکن ماتریسی • ","نهاية المسح المصفوفي • ","Конец сканирования матрицы • ","Matris taraması bitti • ","Matrixscan beendet • ");addT("INVALID  ","نامعتبر  ","غير صالح  ","Неверно  ","Geçersiz  ","UNGÜLTIG  ");
    addT("OPEN SAVED SCAN GALLERY","باز کردن گالری پروژه‌های ذخیره‌شده","فتح معرض عمليات المسح المحفوظة","Открыть галерею сохранённых сканирований","Kayıtlı tarama galerisini aç","Gespeicherte Scan-Galerie öffnen");
    addT("SUMER • MAGNETOMETRIC SURVEY SYSTEM\nSingle-channel prototype • Android","SUMER • سامانه پیمایش مغناطیس‌سنجی\nنمونه تک‌کاناله • اندروید","SUMER • نظام المسح المغناطيسي\nنموذج أحادي القناة • Android","SUMER • Система магнитометрической съёмки\nОдноканальный прототип • Android","SUMER • Manyetometrik tarama sistemi\nTek kanallı prototip • Android","SUMER • Magnetometrisches Vermessungssystem\nEinkanal-Prototyp • Android");
    addT("Bluetooth search failed: ","جست‌وجوی بلوتوث ناموفق بود: ","فشل البحث عن Bluetooth: ","Не удалось выполнить поиск Bluetooth: ","Bluetooth araması başarısız: ","Bluetooth-Suche fehlgeschlagen: ");
    addT("The app needs at least four points for a 3D surface","برای سطح سه‌بعدی حداقل چهار نقطه لازم است","يحتاج التطبيق إلى أربع نقاط على الأقل لسطح ثلاثي الأبعاد","Для 3D-поверхности нужно не менее четырёх точек","3B yüzey için en az dört nokta gerekir","Für eine 3D-Oberfläche sind mindestens vier Punkte erforderlich");

    addT("MAGNETOMETRIC SURVEY SYSTEM","سامانه پیمایش مغناطیس‌سنجی","نظام المسح المغناطيسي","Система магнитометрической съёмки","Manyetometrik tarama sistemi","Magnetometrisches Vermessungssystem");
    addT("Theme","پوسته","السمة","Тема","Tema","Design");addT("CALIBRATING","در حال کالیبراسیون","جارٍ المعايرة","Калибровка","Kalibre ediliyor","Kalibrierung");addT("samples","نمونه","عينات","отсчётов","örnek","Messwerte");
    addT("BASELINE %.1f  •  CURRENT Δ %+d  •  TONE %d Hz","خط پایه %.1f  •  مقدار فعلی Δ %+d  •  فرکانس صدا %d هرتز","خط الأساس %.1f  •  الحالي Δ %+d  •  النغمة %d هرتز","База %.1f  •  текущее Δ %+d  •  тон %d Гц","Referans %.1f  •  geçerli Δ %+d  •  ton %d Hz","Basis %.1f  •  aktuell Δ %+d  •  Ton %d Hz");
    addT("Point ","نقطه ","نقطة ","Точка ","Nokta ","Punkt ");addT("VIEW 1","نمای ۱","العرض 1","Вид 1","Görünüm 1","Ansicht 1");addT("VIEW 2","نمای ۲","العرض 2","Вид 2","Görünüm 2","Ansicht 2");addT("VIEW 3","نمای ۳","العرض 3","Вид 3","Görünüm 3","Ansicht 3");
    addT("A 3D surface needs at least a 2 × 2 measured area","برای سطح سه‌بعدی حداقل یک محدوده اندازه‌گیری‌شده ۲×۲ لازم است","يحتاج السطح ثلاثي الأبعاد إلى مساحة مقاسة لا تقل عن 2 × 2","Для 3D-поверхности нужна измеренная область не менее 2 × 2","3B yüzey için en az 2 × 2 ölçülmüş alan gerekir","Eine 3D-Oberfläche benötigt einen Messbereich von mindestens 2 × 2");
    addT("MediaStore unavailable","فضای ذخیره‌سازی رسانه در دسترس نیست","خدمة MediaStore غير متاحة","MediaStore недоступен","MediaStore kullanılamıyor","MediaStore nicht verfügbar");addT("Export failed: ","خروجی گرفتن ناموفق بود: ","فشل التصدير: ","Ошибка экспорта: ","Dışa aktarma başarısız: ","Export fehlgeschlagen: ");addT("Send failed: ","ارسال ناموفق بود: ","فشل الإرسال: ","Ошибка отправки: ","Gönderim başarısız: ","Senden fehlgeschlagen: ");
    addT("TX  ","ارسال  ","إرسال  ","ОТПР  ","GÖNDER  ","SENDEN  ");

    addT("MANUAL LIVE DATA INPUT","ورود دستی داده زنده","إدخال بيانات مباشرة يدويًا","Ручной ввод данных в реальном времени","Manuel canlı veri girişi","Manuelle Live-Dateneingabe");addT("MANUAL PIN DATA INPUT","ورود دستی داده نقطه‌ای","إدخال بيانات النقطة يدويًا","Ручной ввод точечных данных","Manuel nokta verisi girişi","Manuelle Punktdateneingabe");
    addT("DATA","داده","بيانات","Данные","Veri","Daten");addT("INPUT","ورودی","إدخال","Ввод","Giriş","Eingabe");addT("OUTPUT","خروجی","إخراج","Выход","Çıkış","Ausgabe");addT("PAIRED","جفت‌شده","مقترن","Сопряжено","Eşleştirildi","Gekoppelt");addT("FOUND","پیدا شد","تم العثور عليه","Найдено","Bulundu","Gefunden");

  }
  @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==BT_REQ&&g.length>=2&&g[0]==PackageManager.PERMISSION_GRANTED&&g[1]==PackageManager.PERMISSION_GRANTED)searchDevices();}
  @Override protected void onDestroy(){
    stopDiscovery();
    disconnect();
    if(scanStorageWorker!=null)scanStorageWorker.shutdown();
    if(deviceHistoryStore!=null)deviceHistoryStore.close();
    super.onDestroy();
  }
}