package br.com.profiler;

import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;
import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;

/** Official open traffic snapshot catalogue; no discovery of private devices. */
final class PublicRoadCatalog {
    static final String SOURCE="Transport Department, HKSAR • DATA.GOV.HK";
    static final String INFO="https://data.gov.hk/en-data/dataset/hk-td-tis_2-traffic-snapshot-images";
    static final String TERMS="https://data.gov.hk/en/terms-and-conditions";
    static final String XML="https://static.data.gov.hk/td/traffic-snapshot-images/code/Traffic_Camera_Locations_En.xml";
    static final String UA="ProfilerAndroid/0.2 (+https://github.com/CHURRUSS/Perfilador)";
    static HttpURLConnection connect(String uri)throws Exception{URL u=new URL(uri);if(!"https".equals(u.getProtocol()))throw new IOException("HTTPS obrigatório");HttpURLConnection c=(HttpURLConnection)u.openConnection();c.setRequestProperty("User-Agent",UA);c.setConnectTimeout(12000);c.setReadTimeout(12000);return c;}
    static JSONArray download()throws Exception{HttpURLConnection c=connect(XML);try(InputStream in=c.getInputStream()){return parse(in);}finally{c.disconnect();}}
    static JSONArray parse(InputStream in)throws Exception{XmlPullParser p=Xml.newPullParser();p.setInput(in,"UTF-8");JSONArray result=new JSONArray();HashMap<String,String> fields=null;int depth=-1;HashSet<String> seen=new HashSet<>();
        for(int event=p.getEventType();event!=XmlPullParser.END_DOCUMENT;event=p.next()){if(event==XmlPullParser.START_TAG){String tag=p.getName().toLowerCase(Locale.ROOT);if(tag.equals("image")){fields=new HashMap<>();depth=p.getDepth();}else if(fields!=null&&p.getDepth()==depth+1&&(tag.equals("key")||tag.equals("description")||tag.equals("latitude")||tag.equals("longitude")))fields.put(tag,p.nextText());}else if(event==XmlPullParser.END_TAG&&fields!=null&&p.getDepth()==depth){try{String id=fields.get("key"),name=fields.get("description");double lat=Double.parseDouble(fields.get("latitude")),lon=Double.parseDouble(fields.get("longitude"));if(id!=null&&id.matches("[A-Za-z0-9_-]{1,50}")&&lat>=22&&lat<=23&&lon>=113&&lon<=115&&seen.add(id)){JSONObject o=new JSONObject();o.put("name",name==null||name.trim().isEmpty()?"Via pública "+id:name.trim());o.put("id",id);o.put("lat",lat);o.put("lon",lon);o.put("public",true);o.put("category","Trânsito");o.put("source",SOURCE);o.put("url","https://tdcctv.data.one.gov.hk/"+id+".JPG");result.put(o);}}catch(Exception ignored){}fields=null;depth=-1;if(result.length()>=1500)break;}}
        if(result.length()==0)throw new IOException("Catálogo sem registros válidos");return result;}
}
