package br.com.profiler;

import android.Manifest;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.*;
import android.net.wifi.*;
import android.location.Location;
import android.location.LocationManager;
import android.location.LocationListener;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.text.DateFormat;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.webkit.*;
import androidx.activity.ComponentActivity;
import androidx.camera.core.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.objects.*;
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions;
import com.google.mlkit.vision.face.*;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import org.json.*;
import java.util.*;

public class MainActivity extends ComponentActivity {
    static final int BG=0xff0b1118, PANEL=0xff14212c, INK=0xffeef5f7, MUTED=0xff9eb0bc, CYAN=0xff62e1dd;
    static final int BORDER=0xff304654, AMBER=0xfff1bd70;
    static final String CET_VIEW="https://cameras.cetsp.com.br/View/Cam.aspx";
    static final String DER_MAP="https://www.der.sp.gov.br/WebSite/Servicos/ServicosOnline/CamerasOnlineMapa.aspx";
    static final String DER_LIST="https://www.der.sp.gov.br/WebSite/Servicos/ServicosOnline/CamerasOnline.aspx";
    WebView publicPortal;
    CameraMap mapView; LocationManager locationManager; LocationListener locationListener;
    TextView gpsInfo; Runnable gpsTimeout; int gpsGeneration=0; Location bestFix;
    String mapFilter="Todas"; boolean mapImported=false, catalogLoading=false; TextView mapInfo;
    Bitmap snapshot; long snapshotFetched=0; boolean snapshotLoading=false;
    final HashMap<String,Long> lastPublicFetch=new HashMap<>();
    JSONObject activeSnapshot; ImageView activeImage; TextView refreshInfo;
    boolean autoRefresh=true, resumeVideo=false; long nextSnapshotAt=0, receivedAt=0;
    String cachedSource=""; Bitmap cachedSnapshot; long cachedReceivedAt=0;
    final Runnable refreshTick=new Runnable(){public void run(){
        if(!foreground||!mode.equals("snapshot")||activeSnapshot==null)return;
        updateRefreshInfo();
        if(autoRefresh&&!snapshotLoading&&SystemClock.elapsedRealtime()>=nextSnapshotAt)fetchSnapshot(activeSnapshot,activeImage);
        h.postDelayed(this,500L);
    }};
    final Handler h=new Handler(Looper.getMainLooper());
    LinearLayout root, body; TextView status, output; FrameLayout viewport; Overlay overlay;
    PreviewView preview; ProcessCameraProvider camera; PlayerView remote; ExoPlayer player;
    ObjectDetector objects; FaceDetector faces; TextRecognizer reader;
    boolean busy=false, running=false, foreground=false; int epoch=0; String mode="home", scan="objects";
    Runnable afterPermission; BluetoothLeScanner ble; ScanCallback bleCallback; BroadcastReceiver wifiReceiver;
    final HashSet<String> nearby=new HashSet<>();
    android.content.SharedPreferences prefs;
    @Override public void onCreate(Bundle b){super.onCreate(b); prefs=getSharedPreferences("profiler",MODE_PRIVATE);
        objects=ObjectDetection.getClient(new ObjectDetectorOptions.Builder().setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE).enableMultipleObjects().enableClassification().build());
        faces=FaceDetection.getClient(new FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST).build());
        reader=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS); home(); }
    int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
    GradientDrawable shape(int color,int stroke){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(10));d.setStroke(dp(1),stroke);return d;}
    TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setPadding(dp(8),dp(6),dp(8),dp(6));t.setFontFeatureSettings("tnum");return t;}
    TextView heading(String s,int size,int color){TextView t=text(s,size,color);t.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));t.setLetterSpacing(.045f);return t;}
    LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    Button button(String s,Runnable action){Button b=new Button(this);b.setText(s);b.setTextColor(INK);b.setTextSize(13);b.setAllCaps(false);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setGravity(Gravity.CENTER);b.setPadding(dp(8),0,dp(8),0);b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x3562e1dd),shape(PANEL,BORDER),null));b.setOnClickListener(v->action.run());LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(48));p.setMargins(dp(3),dp(4),dp(3),dp(4));b.setLayoutParams(p);return b;}
    void add(String s,Runnable r){body.addView(button(s,r));}
    void note(String s){TextView v=text(s,13,MUTED);v.setLineSpacing(dp(3),1);body.addView(v);}
    void report(String s){if(output!=null)output.setText(s);}
    void rowButtons(String[] titles,Runnable[] actions){LinearLayout row=new LinearLayout(this);for(int i=0;i<titles.length;i++){Button b=button(titles[i],actions[i]);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(46),1);lp.setMargins(dp(3),dp(3),dp(3),dp(3));row.addView(b,lp);}body.addView(row);}
    void section(String s){TextView t=heading(s,12,CYAN);t.setPadding(dp(8),dp(18),dp(8),dp(6));body.addView(t);}
    void brazilSources(){
        screen("brazil","BRASIL / TRÂNSITO");
        note("SÃO PAULO • ABC • LITORAL\nVisualizadores oficiais. A frequência das imagens é determinada pelo fornecedor. Os portais não são câmeras individuais do catálogo.");
        section("01 — CÂMERAS DE TRÂNSITO");
        tile("CET","São Paulo capital","Mapa e mosaico de câmeras no visualizador oficial",()->trafficMap(true));
        tile("DER","Rodovias estaduais","Mapa oficial • imagens periódicas, média de 90 segundos",()->trafficMap(false));
        tile("SAI","Anchieta–Imigrantes / ABC e litoral","Condições da via e câmeras • portal Ecovias",()->portal("ECOVIAS IMIGRANTES","https://www.ecoviasimigrantes.com.br/condicoes-da-via"));
        tile("SP99","Rodovia dos Tamoios","Visualizador de câmeras divulgado pela concessionária",()->portal("TAMOIOS","https://www23.concessionariatamoios.com.br/cameras"));
        section("02 — INFORMAÇÕES DE MOBILIDADE");
        tile("SP","ARTESP / tráfego","Informações rodoviárias • não é uma fonte de vídeo",()->portal("ARTESP / TRÁFEGO","https://ccm.artesp.sp.gov.br/rodovias/trafego"));
        note("Visualização apenas. Não há integração de vídeo bruto, reconhecimento automático de indivíduos nem gravação de imagens destes portais. A página pode exigir navegador externo ou estar temporariamente indisponível.");
        add("VOLTAR AO MAPA",this::map);
    }
    void trafficMap(boolean cet){portal(cet?"MAPA / CET-SP":"MAPA / DER-SP",cet?CET_VIEW:DER_MAP,true,cet);}
    void portal(String title,String url){portal(title,url,false,false);}
    void portal(String title,String url,boolean mapMode,boolean cet){
        screen("portal",title);
        if(mapMode){
            // A full-height provider view avoids nested scrolling over the provider map.
            ViewGroup scroll=(ViewGroup)body.getParent();
            scroll.removeView(body);root.removeView(scroll);
            root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
            body.setPadding(0,dp(4),0,0);
            rowButtons(new String[]{"‹ MAPA LOCAL","CET / CAPITAL","DER / RODOVIAS"},new Runnable[]{this::map,()->trafficMap(true),()->trafficMap(false)});
            note(cet?"CET • selecione as câmeras pelo botão de mapa do visualizador. Atualização controlada pela CET.":"DER • toque nas câmeras do mapa oficial. Média informada: 90 s por imagem.");
        }else{
            note("FONTE OFICIAL / VISUALIZAÇÃO\nO conteúdo e a atualização são controlados pelo fornecedor.");
            rowButtons(new String[]{"‹ BRASIL","NAVEGADOR EXTERNO"},new Runnable[]{this::brazilSources,()->openUri(url)});
        }
        TextView state=text("Carregando página oficial…",12,CYAN);body.addView(state);
        WebView w=new WebView(this);publicPortal=w;
        WebSettings settings=w.getSettings();settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);settings.setAllowFileAccess(false);settings.setAllowContentAccess(false);settings.setGeolocationEnabled(false);settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);settings.setJavaScriptCanOpenWindowsAutomatically(false);settings.setSupportMultipleWindows(false);settings.setMediaPlaybackRequiresUserGesture(true);settings.setUseWideViewPort(true);settings.setLoadWithOverviewMode(true);
        w.setWebChromeClient(new WebChromeClient(){@Override public void onPermissionRequest(PermissionRequest request){request.deny();}});
        w.setWebViewClient(new WebViewClient(){
            boolean pageFailed=false;
            @Override public void onPageStarted(WebView view,String page,Bitmap icon){pageFailed=false;if(publicPortal==view)state.setText("Carregando fonte oficial…");}
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){Uri u=request.getUrl();if(!request.isForMainFrame())return false;String host=u.getHost();if(!"https".equalsIgnoreCase(u.getScheme())||host==null)return true;host=host.toLowerCase(Locale.ROOT);if(host.equals("cetsp.com.br")||host.endsWith(".cetsp.com.br")||host.equals("der.sp.gov.br")||host.endsWith(".der.sp.gov.br")||host.equals("ecoviasimigrantes.com.br")||host.endsWith(".ecoviasimigrantes.com.br")||host.equals("concessionariatamoios.com.br")||host.endsWith(".concessionariatamoios.com.br")||host.equals("ccm.artesp.sp.gov.br"))return false;openUri(u.toString());return true;}
            @Override public void onPageFinished(WebView view,String page){if(publicPortal==view&&!pageFailed)state.setText("Página carregada • estado das imagens depende da fonte.");}
            @Override public void onReceivedError(WebView view,WebResourceRequest request,WebResourceError error){if(publicPortal==view&&request.isForMainFrame()){pageFailed=true;state.setText("Falha ao abrir. Tente NAVEGADOR EXTERNO.");}}
            @Override public void onReceivedHttpError(WebView view,WebResourceRequest request,WebResourceResponse response){if(publicPortal==view&&request.isForMainFrame()){pageFailed=true;state.setText("Portal retornou HTTP "+response.getStatusCode()+". Tente NAVEGADOR EXTERNO.");}}
        });
        w.setBackgroundColor(Color.WHITE);
        body.addView(w,mapMode?new LinearLayout.LayoutParams(-1,0,1):new LinearLayout.LayoutParams(-1,dp(540)));
        Runnable reload=()->{if(publicPortal==w){state.setText("Recarregando…");w.reload();}};
        if(mapMode){
            rowButtons(new String[]{"RECARREGAR","NAVEGADOR EXTERNO"},new Runnable[]{reload,()->openUri(url)});
            if(!cet)rowButtons(new String[]{"LISTA OFICIAL DER","OUTRAS FONTES"},new Runnable[]{()->portal("DER / LISTA",DER_LIST),this::brazilSources});
            else rowButtons(new String[]{"COMO USAR CET","OUTRAS FONTES"},new Runnable[]{()->portal("CET / AJUDA","https://www.cetsp.com.br/consultas/cameras-cet.aspx"),this::brazilSources});
        }else add("RECARREGAR PORTAL",reload);
        w.loadUrl(url);
    }
    String netState(){try{ConnectivityManager c=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);Network n=c.getActiveNetwork();NetworkCapabilities k=n==null?null:c.getNetworkCapabilities(n);if(k==null)return "OFFLINE";return k.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)?"INTERNET DISPONÍVEL":"REDE SEM INTERNET VALIDADA";}catch(Exception e){return "REDE NÃO VERIFICADA";}}
    void screen(String name,String title){stop();mode=name;root=column();root.setBackgroundColor(BG);root.setPadding(dp(14),dp(8),dp(14),dp(8));setContentView(root);
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);LinearLayout brand=column();TextView logo=heading("PROFILER  /  03.1",12,CYAN);logo.setPadding(dp(8),dp(3),dp(8),0);brand.addView(logo);brand.addView(heading(title,24,INK));bar.addView(brand,new LinearLayout.LayoutParams(0,-2,1));if(!name.equals("home")){Button back=button("‹ MENU",this::home);bar.addView(back,new LinearLayout.LayoutParams(dp(86),dp(44)));}root.addView(bar);
        status=text("●  PROCESSAMENTO LOCAL  /  "+netState(),10,CYAN);root.addView(status);View line=new View(this);line.setBackgroundColor(BORDER);root.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);body=column();body.setPadding(0,dp(6),0,dp(14));scroll.addView(body);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));output=null;}
    void tile(String id,String title,String desc,Runnable action){LinearLayout card=column();card.setPadding(dp(10),dp(7),dp(10),dp(8));card.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x3562e1dd),shape(PANEL,BORDER),null));LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);TextView index=heading(id,12,CYAN);top.addView(index);TextView label=heading(title,17,INK);top.addView(label,new LinearLayout.LayoutParams(0,-2,1));top.addView(text("›",22,CYAN));card.addView(top);TextView sub=text(desc,12,MUTED);sub.setLineSpacing(dp(2),1);card.addView(sub);card.setOnClickListener(v->action.run());card.setFocusable(true);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(5),0,dp(5));body.addView(card,lp);}
    void home(){screen("home","CENTRAL ctOS");LinearLayout hero=column();hero.setPadding(dp(8),dp(8),dp(8),dp(8));hero.setBackground(shape(0xff122b32,0xff36645f));hero.addView(heading("SISTEMA OPERACIONAL",20,INK));hero.addView(text("v0.3.1  /  independente  •  Android",12,CYAN));hero.addView(text("Fontes próprias: "+entries().length()+"  |  Catálogo público: "+publicEntries().length()+"\n"+netState()+"\nIA no aparelho • sem servidor próprio",13,INK));body.addView(hero);section("01 — MÓDULOS");tile("01","Perfilador visual","Câmera do aparelho • objetos, rostos anônimos e OCR",this::cameraScreen);tile("02","Central de câmeras","Vídeo autorizado e imagens públicas de trânsito",this::catalog);tile("BR","Fontes brasileiras","CET • DER • Ecovias • Tamoios • ARTESP",this::brazilSources);tile("03","Mapa ctOS","Mapa navegável • GPS opcional • filtros de fontes",this::map);tile("04","Scanner de rede","Wi-Fi, sinais BLE e dados da conexão atual",this::network);tile("05","Banco local","Catálogos, fontes e informações de armazenamento",this::database);tile("06","Dispositivos próprios","Abrir painéis de equipamentos autorizados",this::devices);note("Dados reais quando disponíveis. Fontes de terceiros podem estar indisponíveis.");}
    void stop(){if(publicPortal!=null){publicPortal.stopLoading();publicPortal.onPause();if(publicPortal.getParent() instanceof ViewGroup)((ViewGroup)publicPortal.getParent()).removeView(publicPortal);publicPortal.destroy();publicPortal=null;}if(mapView!=null){mapView.close();mapView=null;}stopLocation();gpsInfo=null;mapInfo=null;snapshot=null;snapshotFetched=0;snapshotLoading=false;activeSnapshot=null;activeImage=null;refreshInfo=null;nextSnapshotAt=0;receivedAt=0;resumeVideo=false;epoch++;running=false;busy=false;h.removeCallbacksAndMessages(null);if(camera!=null){camera.unbindAll();camera=null;}if(player!=null){player.release();player=null;}remote=null;preview=null;overlay=null;stopBle();if(wifiReceiver!=null){try{unregisterReceiver(wifiReceiver);}catch(Exception ignored){}wifiReceiver=null;}}
    void ask(String[] permissions,Runnable action){ArrayList<String> missing=new ArrayList<>();for(String p:permissions)if(checkSelfPermission(p)!=PackageManager.PERMISSION_GRANTED)missing.add(p);if(missing.isEmpty()){action.run();return;}afterPermission=action;requestPermissions(missing.toArray(new String[0]),42);}
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] result){super.onRequestPermissionsResult(code,p,result);if(code==43){if(checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED||checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)locate();else gpsMessage("Permissão negada. Autorize a localização nas configurações do Android.");return;}if(code!=42)return;Runnable a=afterPermission;afterPermission=null;for(int r:result)if(r!=PackageManager.PERMISSION_GRANTED){Toast.makeText(this,"Permissão necessária para este módulo.",Toast.LENGTH_LONG).show();return;}if(a!=null&&result.length>0)a.run();}
    void visualFrame(View surface){section("VISUAL / ENTRADA DE IMAGEM");viewport=new FrameLayout(this);viewport.setBackgroundColor(0xff000000);body.addView(viewport,new LinearLayout.LayoutParams(-1,dp(350)));viewport.addView(surface,new FrameLayout.LayoutParams(-1,-1));overlay=new Overlay();viewport.addView(overlay,new FrameLayout.LayoutParams(-1,-1));output=text("Aguardando imagem…",14,INK);output.setBackground(shape(PANEL,BORDER));body.addView(output);}
    void cameraScreen(){screen("camera","VISUAL");scan="objects";preview=new PreviewView(this);preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);preview.setScaleType(PreviewView.ScaleType.FIT_CENTER);visualFrame(preview);add("OBJETOS / classificação aproximada",()->switchScan("objects"));add("ROSTOS / somente contagem local",()->switchScan("faces"));add("TEXTO / leitura sob demanda",()->{scan="text";running=false;analyze();});note("A leitura de texto é temporária; não há consulta de identidade nem registro de placas.");ask(new String[]{Manifest.permission.CAMERA},()->startCamera());}
    void switchScan(String s){scan=s;running=true;if(overlay!=null)overlay.update(Collections.emptyList(),1,1);report("Modo: "+s);schedule();}
    void startCamera(){if(!mode.equals("camera"))return;int e=epoch;com.google.common.util.concurrent.ListenableFuture<ProcessCameraProvider> future=ProcessCameraProvider.getInstance(this);future.addListener(()->{if(e!=epoch)return;try{camera=future.get();Preview p=new Preview.Builder().build();p.setSurfaceProvider(preview.getSurfaceProvider());camera.unbindAll();camera.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,p);running=true;schedule();}catch(Exception ex){report("Câmera indisponível: "+ex.getClass().getSimpleName());}},ContextCompat.getMainExecutor(this));}
    final Runnable tick=()->{if(running&&foreground){analyze();schedule();}};
    void schedule(){h.removeCallbacks(tick);if(running&&foreground)h.postDelayed(tick,800);}
    Bitmap frame(){try{if(preview!=null)return preview.getBitmap();if(remote!=null&&remote.getVideoSurfaceView() instanceof TextureView){TextureView v=(TextureView)remote.getVideoSurfaceView();if(v.isAvailable())return v.getBitmap();}}catch(Exception ignored){}return null;}
    void analyze(){if(busy||!foreground)return;Bitmap full=frame();if(full==null||full.getWidth()<2||full.getHeight()<2){report("Sem quadro de vídeo disponível.");return;}busy=true;int e=epoch;String current=scan;int w=full.getWidth(),height=full.getHeight();float scale=Math.min(1f,640f/Math.max(w,height));Bitmap b=Bitmap.createScaledBitmap(full,Math.max(1,Math.round(w*scale)),Math.max(1,Math.round(height*scale)),true);if(b!=full)full.recycle();InputImage image=InputImage.fromBitmap(b,0);
        if(current.equals("faces")&&mode.equals("camera")){faces.process(image).addOnSuccessListener(results->{if(e!=epoch||!scan.equals(current))return;ArrayList<Mark> marks=new ArrayList<>();for(Face f:results)marks.add(new Mark(f.getBoundingBox(),"ROSTO"));show(marks,b,"Rostos detectados: "+results.size()+"\nIdentidade não consultada.");}).addOnFailureListener(x->fail(e,x)).addOnCompleteListener(t->done(e,b));}
        else if(current.equals("text")&&mode.equals("camera")){reader.process(image).addOnSuccessListener(r->{if(e!=epoch||!scan.equals(current))return;overlay.update(Collections.emptyList(),1,1);String s=r.getText();report(s.isEmpty()?"Nenhum texto legível.":s.substring(0,Math.min(3000,s.length())));}).addOnFailureListener(x->fail(e,x)).addOnCompleteListener(t->done(e,b));}
        else{objects.process(image).addOnSuccessListener(results->{if(e!=epoch||!scan.equals(current))return;ArrayList<Mark> marks=new ArrayList<>();StringBuilder s=new StringBuilder("Objetos candidatos: "+results.size()+"\n");for(DetectedObject o:results){String name="OBJETO";if(!o.getLabels().isEmpty()){DetectedObject.Label l=o.getLabels().get(0);name=l.getText()+" "+Math.round(l.getConfidence()*100)+"%";}marks.add(new Mark(o.getBoundingBox(),name));s.append(name).append('\n');}s.append("Classificação genérica; não é identificação individual.");show(marks,b,s.toString());}).addOnFailureListener(x->fail(e,x)).addOnCompleteListener(t->done(e,b));}}
    void fail(int e,Exception x){if(e==epoch)report("Falha de análise: "+x.getClass().getSimpleName());}
    void done(int e,Bitmap b){b.recycle();if(e==epoch)busy=false;}
    void show(ArrayList<Mark> marks,Bitmap b,String s){if(overlay!=null)overlay.update(marks,b.getWidth(),b.getHeight());report(s);}
    static class Mark{Rect rect;String label;Mark(Rect r,String s){rect=new Rect(r);label=s;}}
    class Overlay extends View{ArrayList<Mark> marks=new ArrayList<>();int sw=1,sh=1;Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);Overlay(){super(MainActivity.this);setClickable(false);}void update(List<Mark> m,int w,int h){marks=new ArrayList<>(m);sw=w;sh=h;invalidate();}protected void onDraw(Canvas c){super.onDraw(c);p.setColor(CYAN);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1.5f));float x=getWidth()/(float)sw,y=getHeight()/(float)sh;for(Mark m:marks){RectF r=new RectF(m.rect.left*x,m.rect.top*y,m.rect.right*x,m.rect.bottom*y);c.drawRect(r,p);p.setStyle(Paint.Style.FILL);p.setTextSize(dp(11));float ty=Math.max(dp(15),r.top-dp(4));float tx=Math.max(dp(2),Math.min(r.left,getWidth()-p.measureText(m.label)-dp(8)));p.setColor(0xe5101a22);c.drawRoundRect(tx-dp(2),ty-dp(13),tx+p.measureText(m.label)+dp(5),ty+dp(4),dp(3),dp(3),p);p.setColor(CYAN);c.drawText(m.label,tx,ty,p);p.setStyle(Paint.Style.STROKE);}p.setStyle(Paint.Style.STROKE);int w=getWidth(),h=getHeight(),k=dp(22);c.drawLine(0,1,k,1,p);c.drawLine(1,0,1,k,p);c.drawLine(w-k,h-1,w,h-1,p);c.drawLine(w-1,h-k,w-1,h,p);}}
    JSONArray entries(){try{return new JSONArray(prefs.getString("cameras","[]"));}catch(Exception x){return new JSONArray();}}
    JSONArray publicEntries(){try{return new JSONArray(prefs.getString("public_roads","[]"));}catch(Exception x){return new JSONArray();}}
    JSONArray combined(){JSONArray a=new JSONArray();for(JSONArray b:new JSONArray[]{entries(),publicEntries()})for(int i=0;i<b.length();i++)if(b.optJSONObject(i)!=null)a.put(b.optJSONObject(i));return a;}
    String category(JSONObject o){return o.optString("category","Própria");}
    String syncLabel(){long t=prefs.getLong("public_roads_sync",0);return t==0?"Ainda não sincronizado":DateFormat.getDateTimeInstance().format(new Date(t));}
    void catalog(){screen("catalog","CÂMERAS");note("Fontes públicas de trânsito e fontes próprias autorizadas. Nenhuma busca de equipamentos expostos.");rowButtons(new String[]{"+ CADASTRAR","MAPA ctOS"},new Runnable[]{this::newCamera,this::map});section("CATÁLOGO PÚBLICO / "+publicEntries().length());note(PublicRoadCatalog.SOURCE+"\nÚltima atualização: "+syncLabel()+"\nImagens de trânsito, não vídeo contínuo. Disponibilidade não verificada até abrir.");add("SINCRONIZAR CATÁLOGO OFICIAL",()->syncPublic(false));add("VER FONTE E TERMOS",()->openUri(PublicRoadCatalog.INFO));rowButtons(new String[]{"MAPA CET","MAPA DER"},new Runnable[]{()->trafficMap(true),()->trafficMap(false)});add("BRASIL / OUTROS PORTAIS",this::brazilSources);section("FONTES PRÓPRIAS / "+entries().length());JSONArray a=entries();for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o==null)continue;final int n=i;tile("CAM",o.optString("name"),category(o)+" • "+(o.has("lat")?"Com coordenadas":"Sem coordenadas"),()->openCamera(o));add("Remover: "+o.optString("name"),()->new android.app.AlertDialog.Builder(this).setMessage("Remover do catálogo?").setPositiveButton("Remover",(d,w)->{JSONArray x=entries();x.remove(n);prefs.edit().putString("cameras",x.toString()).apply();catalog();}).setNegativeButton("Cancelar",null).show());}if(a.length()==0)note("Nenhuma fonte própria cadastrada.");section("INFORMAÇÕES");note("Os pontos públicos são acessados pelo mapa. Hong Kong possui catálogo nativo. CET e DER possuem mapas oficiais integrados à navegação; imagens brutas e análise não integradas.");}
    void syncPublic(boolean focus){if(catalogLoading){Toast.makeText(this,"Sincronização em andamento",Toast.LENGTH_SHORT).show();return;}catalogLoading=true;final int e=epoch;status.setText("SINCRONIZANDO FONTE OFICIAL…");new Thread(()->{JSONArray result=null;String failure="";try{result=PublicRoadCatalog.download();}catch(Exception x){failure=x.getClass().getSimpleName();}final JSONArray data=result;final String error=failure;runOnUiThread(()->{catalogLoading=false;if(isDestroyed())return;if(data!=null){prefs.edit().putString("public_roads",data.toString()).putLong("public_roads_sync",System.currentTimeMillis()).apply();if(e==epoch&&mode.equals("map")){refreshMap();if(focus&&mapView!=null){mapFilter="Todas";refreshMap();mapView.center(22.32,114.17,12);}status.setText("CATÁLOGO ATUALIZADO / "+data.length()+" fontes");}else if(e==epoch&&mode.equals("catalog"))catalog();else if(mode.equals("map"))refreshMap();}else if(e==epoch){status.setText("FALHA NA SINCRONIZAÇÃO / "+error);Toast.makeText(this,"Fonte indisponível. Catálogo anterior preservado.",Toast.LENGTH_LONG).show();}});},"road-catalog").start();}
    void openCamera(JSONObject o){if(o.optBoolean("public")){snapshotScreen(o);return;}String path=Uri.parse(o.optString("url")).getPath();if(path!=null&&(path.toLowerCase(Locale.ROOT).endsWith(".jpg")||path.toLowerCase(Locale.ROOT).endsWith(".jpeg")||path.toLowerCase(Locale.ROOT).endsWith(".png")))snapshotScreen(o);else play(o);}
    long snapshotInterval(JSONObject source){return source.optBoolean("public")?120000L:3000L;}
    String snapshotKey(JSONObject source){return source.optString("url");}
    void updateRefreshInfo(){if(refreshInfo==null||activeSnapshot==null)return;
        String last=receivedAt==0?"nenhuma imagem recebida nesta sessão":DateFormat.getTimeInstance().format(new Date(receivedAt));
        long seconds=Math.max(0L,(nextSnapshotAt-SystemClock.elapsedRealtime()+999L)/1000L);
        String state=snapshotLoading?"RECEBENDO IMAGEM":!autoRefresh?"AUTO PAUSADO":seconds>0?"PRÓXIMA CONSULTA EM "+seconds+" s":"PRONTA PARA CONSULTAR";
        refreshInfo.setText(state+"  /  "+(snapshotInterval(activeSnapshot)/1000L)+" s\nÚltima recepção: "+last+"\nHorário real da captura: não verificado");
    }
    void startRefreshTick(){h.removeCallbacks(refreshTick);if(foreground&&activeSnapshot!=null)h.post(refreshTick);}
    void snapshotScreen(JSONObject source){
        screen("snapshot","IMAGEM REMOTA");boolean pub=source.optBoolean("public");activeSnapshot=source;autoRefresh=true;
        note(source.optString("name"));note(pub?PublicRoadCatalog.SOURCE+"\nIMAGEM PERIÓDICA / a fonte publica a cada 2 min. Não é vídeo ao vivo.":"FONTE PRÓPRIA / atualização de imagem a cada 3 s, conforme disponibilidade.");
        ImageView image=new ImageView(this);activeImage=image;image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setBackgroundColor(Color.BLACK);body.addView(image,new LinearLayout.LayoutParams(-1,dp(280)));
        refreshInfo=text("",12,CYAN);refreshInfo.setBackground(shape(PANEL,BORDER));body.addView(refreshInfo);
        output=text("Aguardando imagem…",14,INK);output.setBackground(shape(PANEL,BORDER));body.addView(output);
        if(snapshotKey(source).equals(cachedSource)&&cachedSnapshot!=null){snapshot=cachedSnapshot;receivedAt=cachedReceivedAt;image.setImageBitmap(snapshot);report("Última imagem recebida nesta sessão. Aguardando nova consulta.");}
        if(pub&&lastPublicFetch.containsKey(snapshotKey(source)))nextSnapshotAt=lastPublicFetch.get(snapshotKey(source))+snapshotInterval(source);
        Button toggle=button("PAUSAR ATUALIZAÇÃO AUTOMÁTICA",()->{});toggle.setOnClickListener(v->{autoRefresh=!autoRefresh;toggle.setText(autoRefresh?"PAUSAR ATUALIZAÇÃO AUTOMÁTICA":"RETOMAR ATUALIZAÇÃO AUTOMÁTICA");updateRefreshInfo();startRefreshTick();});body.addView(toggle);
        add("ATUALIZAR IMAGEM",()->fetchSnapshot(source,image));add("ANÁLISE GERAL / QUADRO ATUAL",this::analyzeSnapshot);
        if(pub){note("Consulta apenas da câmera aberta. Sem identificação ou acompanhamento de pessoas e placas.");add("FONTE / TERMOS DE USO",()->openUri(PublicRoadCatalog.TERMS));}
        add("VOLTAR AO MAPA",this::map);updateRefreshInfo();startRefreshTick();
    }
    void fetchSnapshot(JSONObject source,ImageView image){
        if(!foreground||!mode.equals("snapshot")||activeSnapshot!=source||snapshotLoading)return;
        long now=SystemClock.elapsedRealtime();boolean pub=source.optBoolean("public");String key=snapshotKey(source);
        long allowed=nextSnapshotAt;if(pub&&lastPublicFetch.containsKey(key))allowed=Math.max(allowed,lastPublicFetch.get(key)+snapshotInterval(source));
        if(now<allowed){updateRefreshInfo();return;}
        snapshotLoading=true;nextSnapshotAt=now+snapshotInterval(source);if(pub)lastPublicFetch.put(key,now);final int e=epoch;updateRefreshInfo();
        new Thread(()->{Bitmap b=null;try{HttpURLConnection c=PublicRoadCatalog.connect(source.optString("url"));c.setUseCaches(false);c.setRequestProperty("Cache-Control","no-cache");try(InputStream in=c.getInputStream()){b=BitmapFactory.decodeStream(in);}finally{c.disconnect();}}catch(Exception ignored){}
            final Bitmap result=b;runOnUiThread(()->{if(e!=epoch||isDestroyed())return;snapshotLoading=false;
                if(result==null){if(!pub)nextSnapshotAt=Math.max(nextSnapshotAt,SystemClock.elapsedRealtime()+10000L);report("Fonte sem nova imagem. Último quadro preservado, se disponível.");updateRefreshInfo();return;}
                snapshot=result;receivedAt=System.currentTimeMillis();cachedSource=key;cachedSnapshot=result;cachedReceivedAt=receivedAt;image.setImageBitmap(result);
                if(!busy)report("Imagem recebida: "+result.getWidth()+" × "+result.getHeight()+"\nRecepção não confirma nova captura nem câmera ativa.");updateRefreshInfo();
            });},"road-image").start();
    }
    void analyzeSnapshot(){if(snapshot==null||busy||snapshotLoading){report("Aguarde um quadro disponível.");return;}int e=epoch;busy=true;Bitmap b=snapshot;objects.process(InputImage.fromBitmap(b,0)).addOnSuccessListener(rows->{if(e==epoch)report("Objetos candidatos no quadro: "+rows.size()+"\nEstimativa genérica, não uma contagem validada de veículos.");}).addOnFailureListener(x->fail(e,x)).addOnCompleteListener(t->{if(e==epoch)busy=false;});}
    EditText field(LinearLayout l,String hint){EditText t=new EditText(this);t.setSingleLine(true);t.setTextColor(INK);t.setHintTextColor(MUTED);t.setHint(hint);l.addView(t);return t;}
    void newCamera(){LinearLayout l=column();l.setPadding(dp(16),0,dp(16),0);EditText name=field(l,"Nome da câmera"),url=field(l,"URL HTTPS (vídeo/imagem) ou RTSP próprio"),lat=field(l,"Latitude (opcional)"),lon=field(l,"Longitude (opcional)");Spinner type=new Spinner(this);String[] cats={"Própria","Trânsito","Rodovia","Turismo","Meteorologia"};type.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,cats));l.addView(type);CheckBox ok=new CheckBox(this);ok.setText("Tenho autorização para visualizar e processar esta fonte.");l.addView(ok);android.app.AlertDialog d=new android.app.AlertDialog.Builder(this).setTitle("Cadastrar fonte").setView(l).setPositiveButton("Salvar",null).setNegativeButton("Cancelar",null).create();d.show();d.getButton(-1).setOnClickListener(v->{try{String n=name.getText().toString().trim(),u=url.getText().toString().trim();Uri uri=Uri.parse(u);if(n.isEmpty()||!ok.isChecked()||uri.getHost()==null||uri.getUserInfo()!=null||!("https".equalsIgnoreCase(uri.getScheme())||"rtsp".equalsIgnoreCase(uri.getScheme())))throw new Exception("Informe nome, URL sem credenciais e autorização.");JSONObject o=new JSONObject();o.put("name",n);o.put("url",u);o.put("category",type.getSelectedItem().toString());String la=lat.getText().toString().trim(),lo=lon.getText().toString().trim();if(!la.isEmpty()||!lo.isEmpty()){double x=Double.parseDouble(la),y=Double.parseDouble(lo);if(!Double.isFinite(x)||!Double.isFinite(y)||Math.abs(x)>90||Math.abs(y)>180)throw new Exception("Coordenadas inválidas.");o.put("lat",x);o.put("lon",y);}JSONArray a=entries();a.put(o);prefs.edit().putString("cameras",a.toString()).apply();d.dismiss();catalog();}catch(Exception x){Toast.makeText(this,"Não foi possível salvar. Confira URL, autorização e coordenadas.",Toast.LENGTH_LONG).show();}});}
    @androidx.media3.common.util.UnstableApi void play(JSONObject source){screen("remote","CÂMERA REMOTA");scan="objects";note(source.optString("name"));remote=(PlayerView)getLayoutInflater().inflate(br.com.profiler.R.layout.player,body,false);visualFrame(remote);player=new ExoPlayer.Builder(this).build();remote.setPlayer(player);player.addListener(new Player.Listener(){public void onPlayerError(PlaybackException e){report("Falha na transmissão: "+e.getErrorCodeName());}});try{player.setMediaItem(MediaItem.fromUri(source.optString("url")));player.prepare();player.play();}catch(Exception x){report("Não foi possível abrir a fonte.");}add("INICIAR ANÁLISE GENÉRICA",()->switchScan("objects"));add("PARAR ANÁLISE",()->{running=false;h.removeCallbacks(tick);overlay.update(Collections.emptyList(),1,1);report("Análise interrompida.");});note("Sem reconhecimento facial, OCR ou identificação de indivíduos em câmeras remotas. A análise depende de quadros acessíveis e do formato do vídeo.");}
    void network(){screen("network","REDE");note("Leitura de sinais próximos e informações da conexão atual. Sem tentativa de acesso a redes externas.");output=text("Selecione um scanner.",13,INK);body.addView(output);add("WI-FI / redes próximas",()->ask(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},this::wifi));add("BLUETOOTH / contagem BLE",()->{String[] p=Build.VERSION.SDK_INT>=31?new String[]{Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT}:new String[]{Manifest.permission.ACCESS_FINE_LOCATION};ask(p,this::bluetooth);});add("CONEXÃO ATUAL",this::connection);}
    @SuppressWarnings("deprecation") void wifi(){if(!mode.equals("network"))return;try{WifiManager wm=(WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE);if(wm==null||!wm.isWifiEnabled()){report("Wi-Fi desligado.");return;}if(wifiReceiver!=null)try{unregisterReceiver(wifiReceiver);}catch(Exception ignored){}wifiReceiver=new BroadcastReceiver(){public void onReceive(Context c,Intent i){if(mode.equals("network"))wifiResults(wm,i.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED,false));}};IntentFilter f=new IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION);if(Build.VERSION.SDK_INT>=33)registerReceiver(wifiReceiver,f,Context.RECEIVER_EXPORTED);else registerReceiver(wifiReceiver,f);boolean ok=wm.startScan();wifiResults(wm,false);if(!ok)status.setText("WI-FI / cache ou limite de varredura");}catch(Exception x){report("Ative localização e Wi-Fi; confira permissões.");}}
    void wifiResults(WifiManager wm,boolean fresh){try{List<android.net.wifi.ScanResult> rows=wm.getScanResults();StringBuilder s=new StringBuilder(fresh?"Resultados atualizados\n":"Últimos resultados disponíveis\n");for(android.net.wifi.ScanResult r:rows)s.append(r.SSID.isEmpty()?"Rede sem nome":r.SSID).append("  |  ").append(r.level).append(" dBm  |  ").append(r.frequency).append(" MHz\n");if(rows.isEmpty())s.append("Nenhuma rede retornada pelo Android.");report(s.toString());}catch(Exception e){report("Resultados Wi-Fi indisponíveis.");}}
    void stopBle(){if(ble!=null&&bleCallback!=null)try{ble.stopScan(bleCallback);}catch(Exception ignored){}ble=null;bleCallback=null;nearby.clear();}
    void bluetooth(){if(!mode.equals("network"))return;stopBle();try{BluetoothManager bm=(BluetoothManager)getSystemService(BLUETOOTH_SERVICE);BluetoothAdapter a=bm==null?null:bm.getAdapter();if(a==null||!a.isEnabled()){report("Bluetooth desligado ou indisponível.");return;}ble=a.getBluetoothLeScanner();if(ble==null){report("Scanner BLE indisponível.");return;}int e=epoch;bleCallback=new ScanCallback(){public void onScanResult(int type,android.bluetooth.le.ScanResult r){if(e!=epoch)return;nearby.add(r.getDevice().getAddress());report("Emissões BLE distintas: "+nearby.size()+"\nContagem aproximada, sem nomes, endereços ou histórico.");}public void onScanFailed(int code){if(e==epoch)report("Falha BLE: "+code);}};ble.startScan(bleCallback);report("Escaneando BLE por 10 segundos…");h.postDelayed(()->{int count=nearby.size();stopBle();if(e==epoch)report("Emissões BLE distintas: "+count+"\nFim da leitura. Contagem aproximada.");},10000);}catch(Exception x){report("Permissão ou Bluetooth indisponível.");}}
    void connection(){try{ConnectivityManager c=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);Network n=c.getActiveNetwork();LinkProperties l=n==null?null:c.getLinkProperties(n);NetworkCapabilities k=n==null?null:c.getNetworkCapabilities(n);if(l==null){report("Sem rede ativa.");return;}StringBuilder s=new StringBuilder("Interface: "+l.getInterfaceName()+"\nTipo: "+(k!=null&&k.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?"Wi-Fi":"Outra conexão")+"\nEndereços do aparelho:\n");for(LinkAddress a:l.getLinkAddresses())s.append(a).append('\n');for(RouteInfo r:l.getRoutes())if(r.isDefaultRoute()&&r.getGateway()!=null)s.append("Gateway: ").append(r.getGateway().getHostAddress()).append('\n');report(s.toString());}catch(Exception x){report("Não foi possível consultar a rede.");}}
    void map(){screen("map","MAPA ctOS");note("Mapa local • câmeras próprias e catálogo Hong Kong. Para São Paulo, utilize os mapas oficiais abaixo.");rowButtons(new String[]{"SÃO PAULO / CET","DER / RODOVIAS"},new Runnable[]{()->trafficMap(true),()->trafficMap(false)});mapInfo=text("",12,INK);body.addView(mapInfo);gpsInfo=text("GPS / toque em LOCALIZAR para centralizar",12,CYAN);body.addView(gpsInfo);Spinner filters=new Spinner(this);String[] names={"Todas","Trânsito","Rodovia","Turismo","Meteorologia","Própria"};filters.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,names));int ix=Arrays.asList(names).indexOf(mapFilter);filters.setSelection(Math.max(0,ix));body.addView(filters);mapView=new CameraMap(this,this::cameraDetail);body.addView(mapView,new LinearLayout.LayoutParams(-1,dp(400)));rowButtons(new String[]{"−","+","◎ LOCALIZAR"},new Runnable[]{()->{if(mapView!=null)mapView.changeZoom(-1);},()->{if(mapView!=null)mapView.changeZoom(1);},this::locateRequest});rowButtons(new String[]{"SP / MAPA LOCAL","HONG KONG"},new Runnable[]{()->{stopLocation();gpsMessage("GPS / navegação manual");if(mapView!=null)mapView.center(-23.55,-46.63,10);},()->{stopLocation();gpsMessage("GPS / navegação manual");if(mapView!=null)mapView.center(22.32,114.17,12);if(publicEntries().length()==0)syncPublic(false);}});filters.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(android.widget.AdapterView<?> p,View v,int i,long id){mapFilter=names[i];refreshMap();}public void onNothingSelected(android.widget.AdapterView<?> p){}});refreshMap();add("ATUALIZAR CATÁLOGO PÚBLICO",()->syncPublic(false));add("+ CADASTRAR FONTE AUTORIZADA",this::newCamera);add("BRASIL / CÂMERAS E TRÂNSITO",this::brazilSources);add("ABRIR CATÁLOGO",this::catalog);add("CRÉDITOS E MAPA / REPORTAR ERRO",()->openUri("https://www.openstreetmap.org/fixthemap"));note("Catálogo nativo: "+PublicRoadCatalog.SOURCE+". Brasil: os marcadores são apresentados pelos mapas oficiais CET e DER. O mapa local não inclui imagens brasileiras sem integração autorizada.");if(!mapImported&&publicEntries().length()==0){mapImported=true;syncPublic(false);}if(checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED||checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)locate();}
    void refreshMap(){if(mapView==null)return;JSONArray a=combined(),f=new JSONArray();for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o==null||!o.has("lat")||!o.has("lon"))continue;if(mapFilter.equals("Todas")||mapFilter.equals(category(o)))f.put(o);}mapView.setPoints(f);if(mapInfo!=null)mapInfo.setText(f.length()+" fontes georreferenciadas / filtro: "+mapFilter+"\nSincronização Hong Kong: "+syncLabel()+"\nCET e DER: mapas oficiais separados. Status das imagens: não verificado");}
    void cameraDetail(JSONObject o){String info=category(o)+"\n"+o.optDouble("lat")+", "+o.optDouble("lon")+"\n"+(o.optBoolean("public")?PublicRoadCatalog.SOURCE+"\nImagem periódica de trânsito":"Fonte cadastrada localmente")+"\nDisponibilidade: consultar ao abrir";new android.app.AlertDialog.Builder(this).setTitle(o.optString("name")).setMessage(info).setPositiveButton("Abrir fonte",(d,w)->openCamera(o)).setNegativeButton("Voltar",null).show();}
    void gpsMessage(String message){if(gpsInfo!=null)gpsInfo.setText(message);}
    void stopLocation(){gpsGeneration++;if(gpsTimeout!=null){h.removeCallbacks(gpsTimeout);gpsTimeout=null;}if(locationManager!=null&&locationListener!=null){try{locationManager.removeUpdates(locationListener);}catch(Exception ignored){}}locationListener=null;locationManager=null;bestFix=null;}
    void locateRequest(){if(mapView==null)return;if(checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED||checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)locate();else{gpsMessage("GPS / aguardando permissão do Android");requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},43);}}
    boolean validFix(Location l){if(l==null||!Double.isFinite(l.getLatitude())||!Double.isFinite(l.getLongitude()))return false;long age=SystemClock.elapsedRealtimeNanos()-l.getElapsedRealtimeNanos();return age>=0&&age<=120000000000L;}
    float fixAccuracy(Location l){return l.hasAccuracy()?l.getAccuracy():10000f;}
    void applyFix(Location l,boolean searching){if(mapView==null)return;bestFix=l;mapView.location(l.getLatitude(),l.getLongitude());gpsMessage("GPS / "+(LocationManager.GPS_PROVIDER.equals(l.getProvider())?"satélite":"rede / localização do Android")+" • precisão ~ "+Math.round(fixAccuracy(l))+" m"+(searching?" • refinando…":" • centralizado"));}
    void locate(){
        if(mapView==null)return;
        stopLocation();final int generation=gpsGeneration;final int screenEpoch=epoch;
        final boolean fine=checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;
        final boolean coarse=checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;
        if(!fine&&!coarse){gpsMessage("GPS / sem permissão de localização");return;}
        try{
            locationManager=(LocationManager)getSystemService(LOCATION_SERVICE);
            if(locationManager==null){gpsMessage("GPS / serviço indisponível");return;}
            if(Build.VERSION.SDK_INT>=28&&!locationManager.isLocationEnabled()){
                gpsMessage("GPS / localização desligada no Android");
                new android.app.AlertDialog.Builder(this).setTitle("Ativar localização").setMessage("Ative a localização do aparelho e toque novamente em LOCALIZAR.").setPositiveButton("Configurações",(d,w)->{try{startActivity(new Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS));}catch(Exception ignored){}}).setNegativeButton("Cancelar",null).show();return;
            }
            ArrayList<String> providers=new ArrayList<>();
            for(String provider:locationManager.getProviders(true)){
                if(LocationManager.PASSIVE_PROVIDER.equals(provider))continue;
                if(LocationManager.GPS_PROVIDER.equals(provider)&&!fine)continue;
                providers.add(provider);
                try{Location cached=locationManager.getLastKnownLocation(provider);if(validFix(cached)&&(bestFix==null||fixAccuracy(cached)<fixAccuracy(bestFix)))bestFix=cached;}catch(Exception ignored){}
            }
            if(providers.isEmpty()){gpsMessage("GPS / nenhum provedor disponível. Confira a localização do Android.");stopLocation();return;}
            if(bestFix!=null){Location cached=bestFix;applyFix(cached,true);}else gpsMessage("GPS / buscando satélites e rede… (até 35 s)");
            locationListener=new LocationListener(){
                @Override public void onLocationChanged(Location l){if(generation!=gpsGeneration||screenEpoch!=epoch||mapView==null||!validFix(l))return;if(bestFix==null||fixAccuracy(l)<=fixAccuracy(bestFix)){applyFix(l,true);if(!fine||fixAccuracy(l)<=35f){applyFix(l,false);stopLocation();}}}
                @Override public void onProviderEnabled(String p){}
                @Override public void onProviderDisabled(String p){}
                @Override public void onStatusChanged(String p,int st,Bundle extras){}
            };
            int registered=0;for(String provider:providers){try{locationManager.requestLocationUpdates(provider,1000L,0f,locationListener,Looper.getMainLooper());registered++;}catch(Exception ignored){}}
            if(registered==0){if(bestFix!=null)applyFix(bestFix,false);else gpsMessage("GPS / não foi possível solicitar uma posição. Confira as permissões.");stopLocation();return;}
            gpsTimeout=()->{if(generation!=gpsGeneration||screenEpoch!=epoch||mapView==null)return;if(bestFix!=null)applyFix(bestFix,false);else gpsMessage("GPS / sem posição. Ative localização precisa, Wi-Fi e tente em local aberto.");stopLocation();};
            h.postDelayed(gpsTimeout,35000L);
        }catch(Exception ex){stopLocation();gpsMessage("GPS / indisponível. Confira a permissão e os serviços de localização.");}
    }
    void openUri(String uri){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(uri)));}catch(Exception x){Toast.makeText(this,"Nenhum aplicativo compatível.",Toast.LENGTH_LONG).show();}}
    void database(){screen("database","BANCO LOCAL");note("Fontes próprias: "+entries().length()+"\nCatálogo público: "+publicEntries().length()+"\nÚltima atualização: "+syncLabel()+"\nArmazenamento: preferências privadas do aplicativo.\nNão armazena imagens, rostos, placas, redes vizinhas ou históricos de detecção.");add("APAGAR CATÁLOGO",()->new android.app.AlertDialog.Builder(this).setMessage("Apagar todos os dados locais do catálogo?").setPositiveButton("Apagar",(d,w)->{prefs.edit().clear().apply();database();}).setNegativeButton("Cancelar",null).show());}
    void devices(){screen("devices","DISPOSITIVOS");note("Abra o painel web de um equipamento próprio. A autenticação é feita pelo próprio equipamento; o Perfilador não tenta descobrir senhas nem executar comandos automaticamente.");EditText url=field(body,"https://endereço-do-equipamento");add("ABRIR PAINEL AUTORIZADO",()->{Uri u=Uri.parse(url.getText().toString().trim());if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null){Toast.makeText(this,"Informe uma URL HTTPS sem credenciais.",Toast.LENGTH_LONG).show();return;}new android.app.AlertDialog.Builder(this).setMessage("Abrir painel de equipamento que você possui ou administra?").setPositiveButton("Abrir",(d,w)->openUri(u.toString())).setNegativeButton("Cancelar",null).show();});}
    @Override protected void onStart(){super.onStart();foreground=true;if(publicPortal!=null)publicPortal.onResume();if(running)schedule();if(activeSnapshot!=null)startRefreshTick();if(player!=null&&resumeVideo){resumeVideo=false;player.play();}}
    @Override protected void onStop(){foreground=false;if(publicPortal!=null)publicPortal.onPause();h.removeCallbacks(tick);h.removeCallbacks(refreshTick);stopBle();stopLocation();if(player!=null){resumeVideo=player.getPlayWhenReady();player.pause();}super.onStop();}
    @Override protected void onDestroy(){stop();if(objects!=null)objects.close();if(faces!=null)faces.close();if(reader!=null)reader.close();super.onDestroy();}
}
