package app.creator.pack;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class OfflineSnapshot {
    public static final int MAX_FILES=128, MAX_TOTAL=16*1024*1024;
    private static final class Entry {
        final String mime; final byte[] body;
        Entry(String m,byte[] b){mime=m;body=b.clone();}
    }
    private final String origin;
    private final Map<String,Entry> entries=new LinkedHashMap<>();
    private int size;

    public OfflineSnapshot(Site site){origin=origin(URI.create(site.url));}
    static String origin(URI u){
        if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null)return "";
        return "https://"+u.getHost().toLowerCase(Locale.ROOT)+(u.getPort()<0||u.getPort()==443?"":":"+u.getPort());
    }
    static String key(URI u){
        String path=u.getRawPath();
        return origin(u)+(path==null||path.isEmpty()?"/":path)+(u.getRawQuery()==null?"":"?"+u.getRawQuery());
    }
    public boolean add(URI url,String mime,byte[] body){
        if(!origin.equals(origin(url))||mime==null||!mime.matches("[a-zA-Z0-9!#$&^_.+-]+/[a-zA-Z0-9!#$&^_.+-]+")
            ||body==null||entries.size()>=MAX_FILES||body.length>MAX_TOTAL-size)return false;
        String key=key(url);
        if(entries.containsKey(key))return true;
        entries.put(key,new Entry(mime,body));size+=body.length;return true;
    }
    public int fileCount(){return entries.size();}
    public int byteCount(){return size;}
    public int omittedCount(){return omitted;}
    private int omitted;
    void omit(){omitted++;}
    boolean contains(Site site){return entries.containsKey(key(URI.create(site.url)));}
    Map<String,byte[]> assets(){
        Map<String,byte[]> out=new LinkedHashMap<>();
        StringBuilder index=new StringBuilder();int n=0;
        for(Map.Entry<String,Entry> e:entries.entrySet()){
            String path=String.format(Locale.ROOT,"files/f%04d",++n);
            index.append(e.getKey()).append('\t').append(e.getValue().mime).append('\t').append(path).append('\n');
            out.put("offline/"+path,e.getValue().body);
        }
        out.put("offline/index.tsv",index.toString().getBytes(StandardCharsets.UTF_8));return out;
    }
}
