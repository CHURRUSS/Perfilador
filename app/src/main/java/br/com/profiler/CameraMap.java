package br.com.profiler;

import android.content.Context;
import android.graphics.*;
import android.util.LruCache;
import android.view.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Small native raster map. Only visible tiles requested; no offline bulk download. */
final class CameraMap extends View {
    interface Listener { void selected(JSONObject point); }
    private static final int TILE=256;
    private final float density;
    private final Paint p=new Paint(3);
    private final LruCache<String,Bitmap> images=new LruCache<String,Bitmap>(12*1024*1024){protected int sizeOf(String k,Bitmap b){return b.getByteCount();}};
    private final HashSet<String> pending=new HashSet<>();
    private final HashMap<String,Long> failed=new HashMap<>();
    private final ExecutorService worker=Executors.newFixedThreadPool(2);
    private final File cache;
    private final Listener listener;
    private final ScaleGestureDetector pinch;
    private final GestureDetector gesture;
    private JSONArray points=new JSONArray();
    private double lat=-23.55,lon=-46.63, userLat=Double.NaN,userLon=Double.NaN;
    private int zoom=10;
    private float pinchScale=1;
    private boolean closed=false;
    CameraMap(Context c,Listener l){super(c);listener=l;density=getResources().getDisplayMetrics().density;cache=new File(c.getCacheDir(),"osm-tiles");cache.mkdirs();
        pinch=new ScaleGestureDetector(c,new ScaleGestureDetector.SimpleOnScaleGestureListener(){@Override public boolean onScale(ScaleGestureDetector d){pinchScale*=d.getScaleFactor();if(pinchScale>1.45f){changeZoom(1);pinchScale=1;}else if(pinchScale<.69f){changeZoom(-1);pinchScale=1;}return true;}@Override public boolean onScaleBegin(ScaleGestureDetector d){pinchScale=1;return true;}});
        gesture=new GestureDetector(c,new GestureDetector.SimpleOnGestureListener(){@Override public boolean onDown(android.view.MotionEvent e){return true;}@Override public boolean onScroll(MotionEvent a,MotionEvent b,float dx,float dy){if(pinch.isInProgress())return true;double n=world();lon=wrap((wx(lon)+dx)/n*360-180);lat=invY(wy(lat)+dy,n);invalidate();return true;}@Override public boolean onDoubleTap(MotionEvent e){changeZoom(1);return true;}@Override public boolean onSingleTapConfirmed(MotionEvent e){pick(e.getX(),e.getY());performClick();return true;}});
        setContentDescription("Mapa interativo de fontes de câmeras. Arraste para navegar e use dois dedos ou botões para zoom.");}
    private double world(){return TILE*(1<<zoom);}
    private static double wrap(double x){return ((x+180)%360+360)%360-180;}
    private double wx(double l){return (l+180)/360*world();}
    private double wy(double l){double r=Math.toRadians(Math.max(-85.0511,Math.min(85.0511,l)));return (1-Math.log(Math.tan(r)+1/Math.cos(r))/Math.PI)*world()/2;}
    private static double invY(double y,double n){return Math.max(-85.0511,Math.min(85.0511,Math.toDegrees(Math.atan(Math.sinh(Math.PI*(1-2*y/n))))));}
    void center(double a,double b,int z){lat=Math.max(-85.0511,Math.min(85.0511,a));lon=wrap(b);zoom=Math.max(2,Math.min(18,z));invalidate();}
    void changeZoom(int d){center(lat,lon,zoom+d);}
    void location(double a,double b){userLat=a;userLon=b;center(a,b,14);}
    void setPoints(JSONArray a){points=a;invalidate();}
    private float px(double l){double d=wx(l)-wx(lon),n=world();if(d>n/2)d-=n;if(d< -n/2)d+=n;return (float)(getWidth()/2.0+d);}
    private float py(double a){return (float)(getHeight()/2.0+wy(a)-wy(lat));}
    private void pick(float x,float y){JSONObject best=null;float dist=26*density;for(int i=0;i<points.length();i++){JSONObject o=points.optJSONObject(i);if(o==null||!o.has("lat")||!o.has("lon"))continue;float d=(float)Math.hypot(x-px(o.optDouble("lon")),y-py(o.optDouble("lat")));if(d<dist){dist=d;best=o;}}if(best!=null)listener.selected(best);}
    @Override public boolean performClick(){super.performClick();return true;}
    @Override public boolean onTouchEvent(MotionEvent e){if(e.getActionMasked()==MotionEvent.ACTION_DOWN)getParent().requestDisallowInterceptTouchEvent(true);pinch.onTouchEvent(e);gesture.onTouchEvent(e);if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL)getParent().requestDisallowInterceptTouchEvent(false);return true;}
    @Override protected void onDraw(Canvas c){super.onDraw(c);c.drawColor(0xff14212a);double left=wx(lon)-getWidth()/2.0,top=wy(lat)-getHeight()/2.0;int n=1<<zoom;
        int x0=(int)Math.floor(left/TILE),x1=(int)Math.floor((left+getWidth())/TILE),y0=(int)Math.floor(top/TILE),y1=(int)Math.floor((top+getHeight())/TILE);
        for(int y=y0;y<=y1;y++)for(int x=x0;x<=x1;x++){if(y<0||y>=n)continue;int xx=Math.floorMod(x,n);String key=zoom+"_"+xx+"_"+y;float sx=(float)(x*TILE-left),sy=(float)(y*TILE-top);Bitmap b=images.get(key);if(b!=null){p.setColorFilter(null);c.drawBitmap(b,null,new RectF(sx,sy,sx+TILE,sy+TILE),p);}else{p.setColor(0xff273842);p.setStyle(Paint.Style.STROKE);c.drawRect(sx,sy,sx+TILE,sy+TILE,p);p.setStyle(Paint.Style.FILL);request(key,zoom,xx,y);}}
        p.setColor(0x25101b22);c.drawRect(0,0,getWidth(),getHeight(),p);
        // At small scale use single marker per screen cell to avoid dense overlapping pins.
        HashSet<String> cells=new HashSet<>();for(int i=0;i<points.length();i++){JSONObject o=points.optJSONObject(i);if(o==null||!o.has("lat")||!o.has("lon"))continue;float x=px(o.optDouble("lon")),y=py(o.optDouble("lat"));if(x<0||x>getWidth()||y<0||y>getHeight())continue;String cell=(int)(x/(24*density))+":"+(int)(y/(24*density));if(!cells.add(cell))continue;float r=10*density;p.setColor(0xff101c26);c.drawCircle(x,y,r,p);p.setColor(o.optBoolean("public")?0xff5ee6d5:0xfff1bd70);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2*density);c.drawCircle(x,y,r,p);c.drawRect(x-4*density,y-3*density,x+3*density,y+3*density,p);c.drawLine(x+3*density,y,x+6*density,y-3*density,p);p.setStyle(Paint.Style.FILL);}
        if(Double.isFinite(userLat)){float x=px(userLon),y=py(userLat);p.setColor(0x5545a5ff);c.drawCircle(x,y,14*density,p);p.setColor(0xff45a5ff);c.drawCircle(x,y,5*density,p);}
        p.setTextSize(10*density);p.setColor(0xdd101c26);c.drawRect(0,getHeight()-19*density,getWidth(),getHeight(),p);p.setColor(Color.WHITE);c.drawText("© OpenStreetMap contributors  •  Z"+zoom,5*density,getHeight()-6*density,p);
        if(images.size()==0){p.setColor(0xffe2eef3);p.setTextSize(12*density);c.drawText(failed.isEmpty()?"Carregando mapa…":"Mapa indisponível • confira a conexão",10*density,20*density,p);}}
    private void request(String key,int z,int x,int y){if(closed||pending.size()>=20||pending.contains(key)||failed.getOrDefault(key,0L)>System.currentTimeMillis())return;pending.add(key);worker.execute(()->{Bitmap b=null;File f=new File(cache,key+".png");try{if(f.isFile())b=BitmapFactory.decodeFile(f.getPath());if(b==null||System.currentTimeMillis()-f.lastModified()>7L*86400000){HttpURLConnection conn=(HttpURLConnection)new URL("https://tile.openstreetmap.org/"+z+"/"+x+"/"+y+".png").openConnection();conn.setRequestProperty("User-Agent","ProfilerAndroid/0.2 (+https://github.com/CHURRUSS/Perfilador)");conn.setConnectTimeout(8000);conn.setReadTimeout(8000);if(f.isFile())conn.setIfModifiedSince(f.lastModified());try{int code=conn.getResponseCode();if(code==304)f.setLastModified(System.currentTimeMillis());else if(code==200){try(InputStream in=conn.getInputStream()){Bitmap fresh=BitmapFactory.decodeStream(in);if(fresh!=null){b=fresh;try(FileOutputStream out=new FileOutputStream(f)){fresh.compress(Bitmap.CompressFormat.PNG,100,out);}}}}}finally{conn.disconnect();}}}catch(Exception ignored){}final Bitmap result=b;post(()->{pending.remove(key);if(closed)return;if(result!=null){images.put(key,result);failed.remove(key);}else failed.put(key,System.currentTimeMillis()+60000);invalidate();});});}
    void close(){closed=true;worker.shutdownNow();images.evictAll();pending.clear();}
}
