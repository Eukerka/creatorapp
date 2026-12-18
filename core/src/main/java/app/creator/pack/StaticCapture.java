package app.creator.pack;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.*;
import javax.net.ssl.HttpsURLConnection;

/** Anonymous, bounded, same-origin HTTPS snapshot. No WebView data is used. */
public final class StaticCapture {
    private static final int MAX_FILE=2*1024*1024;
    private static final Pattern TAG=Pattern.compile("(?is)<(script|link|img|source|video|audio|input)\\b((?:[^>\"']|\"[^\"]*\"|'[^']*')*)>");
    private static final Pattern ATTR=Pattern.compile("(?is)([a-z][a-z0-9_:-]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'<>]+))");
    private static final Pattern CSS=Pattern.compile("(?is)url\\(\\s*['\"]?([^\\s'\"()]+)|@import\\s*['\"]([^'\"]+)");
    private static final Pattern JS=Pattern.compile("(?m)\\b(?:import\\s*(?:\\(\\s*|[^\\n]{0,256}?\\sfrom\\s+)?|export[^\\n]{0,256}?\\sfrom\\s+)['\"]((?:/|\\./|\\.\\./)[^'\"]+)['\"]");
    private static final Pattern STATIC_FETCH=Pattern.compile("(?i)\\bfetch\\s*\\(\\s*['\"]([^'\"?#]{1,240}\\.(?:json|csv|tsv|txt|xml|wasm)(?:\\?[^'\"#]{1,90})?)['\"]\\s*\\)");
    private static final Pattern STATIC_URL=Pattern.compile("(?i)\\bnew\\s+URL\\s*\\(\\s*['\"]((?:/|\\./|\\.\\./)[^'\"?#]{1,240}\\.(?:json|csv|tsv|txt|xml|wasm))['\"]\\s*,\\s*import\\.meta\\.url\\s*\\)");
    private StaticCapture(){}
    static class Resource {
        final String mime; final byte[] body;
        Resource(String mime,byte[] body){this.mime=mime;this.body=body;}
    }
    interface Fetch { Resource get(URI uri) throws IOException; }
    public static OfflineSnapshot capture(Site site)throws IOException {
        if(CookieHandler.getDefault()!=null)
            throw new IOException("Офлайн-копия недоступна с глобальными настройками авторизации.");
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(20);
        return capture(site,url->fetch(url,end));
    }
    private static final int MAX_PAGES=12, MAX_DEPTH=3;
    private static final Pattern ANCHOR=Pattern.compile("(?is)<a\\b((?:[^>\"']|\"[^\"]*\"|'[^']*')*)>");
    private static final Pattern BASE=Pattern.compile("(?is)<base\\b((?:[^>\"']|\"[^\"]*\"|'[^']*')*)>");
    private static final Pattern PRIVATE_PATH=Pattern.compile("(?i)(?:^|[/._-])(?:login|log-in|signin|sign-in|signup|register|logout|signout|account|profile|settings|cart|basket|checkout|payment|admin|auth|oauth|session|reset|delete|unsubscribe|token)(?:$|[/._-])");
    private static final class Job {
        final URI url,document;final int depth;final boolean page;
        Job(URI u,URI doc,int d,boolean p){url=u;document=doc;depth=d;page=p;}
    }
    static OfflineSnapshot capture(Site site,Fetch fetch)throws IOException{
        URI start=URI.create(site.url);
        if(start.getRawQuery()!=null||PRIVATE_PATH.matcher(start.getPath()).find())
            throw new IOException("Для офлайн-копии укажи публичный адрес страницы без параметров.");
        String origin=OfflineSnapshot.origin(start);
        OfflineSnapshot out=new OfflineSnapshot(site);
        ArrayDeque<Job> assets=new ArrayDeque<>(), pages=new ArrayDeque<>();
        pages.add(new Job(URI.create(OfflineSnapshot.key(start)),start,0,true));
        Set<String> seen=new HashSet<>();
        Map<String, List<String>> documentFetches=new HashMap<>();
        Set<String> processedDocumentFetches=new HashSet<>();
        int count=0;
        while((!assets.isEmpty()||!pages.isEmpty())&&seen.size()<OfflineSnapshot.MAX_FILES){
            Job job=!assets.isEmpty()?assets.remove():pages.remove(); URI u=job.url;
            String key=u.toASCIIString();
            if(!seen.add(key)){
                enqueueDocumentFetches(key,job.document,documentFetches,processedDocumentFetches,
                    origin,job.depth,assets,out);
                continue;
            }
            boolean first=seen.size()==1;
            if(job.page&&++count>MAX_PAGES){out.omit();continue;}
            try {
                Resource r=fetch.get(u);
                boolean html=r.mime.equals("text/html");
                if(job.page!=html)throw new IOException("Неподдерживаемый тип страницы или ресурса.");
                List<String> deps=refs(r); // validates form/password privacy before saving the page
                if(!out.add(u,r.mime,r.body))throw new IOException("Превышен размер офлайн-копии.");
                URI document=html?baseHref(u,origin,r,out):job.document;
                for(String ref:deps)enqueue(html?document:u,document,origin,ref,job.depth,false,assets,out);
                if(html||r.mime.endsWith("javascript")){
                    String source=new String(r.body,StandardCharsets.UTF_8);
                    Matcher fetches=STATIC_FETCH.matcher(source), urls=STATIC_URL.matcher(source);
                    List<String> refs=new ArrayList<>();
                    for(int i=0;i<64&&fetches.find();i++)refs.add(fetches.group(1));
                    if(!refs.isEmpty())documentFetches.put(key,refs);
                    enqueueDocumentFetches(key,document,documentFetches,processedDocumentFetches,
                        origin,job.depth,assets,out);
                    for(int i=0;i<64&&urls.find();i++)enqueue(u,document,origin,urls.group(1),job.depth,false,assets,out);
                }
                if(html){
                    Matcher tags=ANCHOR.matcher(new String(r.body,StandardCharsets.UTF_8));
                    for(int i=0;i<256&&tags.find();i++){
                        Matcher attrs=ATTR.matcher(tags.group(1));String href=null;boolean skip=false;
                        while(attrs.find()){
                            if("href".equalsIgnoreCase(attrs.group(1)))href=attrs.group(2)!=null?attrs.group(2):attrs.group(3)!=null?attrs.group(3):attrs.group(4);
                            if("download".equalsIgnoreCase(attrs.group(1)))skip=true;
                        }
                        if(href!=null&&!skip)enqueue(document,document,origin,href,job.depth+1,true,pages,out);
                    }
                }
            }catch(IOException e){if(first)throw e;out.omit();}
        }
        if(!assets.isEmpty()||!pages.isEmpty())out.omit();
        return out;
    }
    private static void enqueueDocumentFetches(String key,URI document,Map<String,List<String>> lists,
            Set<String> processed,String origin,int depth,ArrayDeque<Job> assets,OfflineSnapshot out){
        List<String> refs=lists.get(key);
        if(refs==null||!processed.add(key+"\n"+document.toASCIIString()))return;
        for(String ref:refs)enqueue(document,document,origin,ref,depth,false,assets,out);
    }
    private static URI baseHref(URI u,String origin,Resource r,OfflineSnapshot out){
        Matcher tag=BASE.matcher(new String(r.body,StandardCharsets.UTF_8));
        if(tag.find()){
            Matcher attrs=ATTR.matcher(tag.group(1));
            while(attrs.find())if("href".equalsIgnoreCase(attrs.group(1))){
                String href=attrs.group(2)!=null?attrs.group(2):attrs.group(3)!=null?attrs.group(3):attrs.group(4);
                try{
                    URI next=u.resolve(href.replace("&amp;","&")).normalize();
                    if(origin.equals(OfflineSnapshot.origin(next))&&!PRIVATE_PATH.matcher(next.getPath()).find())return next;
                }catch(IllegalArgumentException ignored){}
                out.omit();
                break;
            }
        }
        return u;
    }
    private static void enqueue(URI base,URI document,String origin,String ref,int depth,boolean page,ArrayDeque<Job> queue,OfflineSnapshot out){
        if(ref.isEmpty()||ref.startsWith("#")||ref.startsWith("data:"))return;
        try{
            URI next=base.resolve(ref.replace("&amp;","&")).normalize();
            if(origin.equals(OfflineSnapshot.origin(next))&&next.toASCIIString().length()<=1600
                &&(page?next.getRawQuery()==null&&depth<=MAX_DEPTH: safeQuery(next))
                &&!PRIVATE_PATH.matcher(next.getPath()).find()&&queue.size()<256){
                queue.add(new Job(URI.create(OfflineSnapshot.key(next)),document,depth,page));return;
            }
        }catch(IllegalArgumentException ignored){}
        out.omit();
    }
    private static boolean safeQuery(URI u){
        return u.getRawQuery()==null||u.getRawQuery().matches("(?i)(?:v|ver|version|hash|t|rev)=[a-z0-9_.-]{1,80}");
    }
    private static Resource fetch(URI url,long end)throws IOException{
        if(System.nanoTime()>=end)throw new IOException("Истекло время создания офлайн-копии.");
        for(InetAddress a:InetAddress.getAllByName(url.getHost())){
            byte[] b=a.getAddress();
            if(a.isAnyLocalAddress()||a.isLoopbackAddress()||a.isLinkLocalAddress()||a.isSiteLocalAddress()||a.isMulticastAddress()
                ||(b.length==16&&(b[0]&254)==252)||(b.length==4&&(b[0]&255)==100&&(b[1]&192)==64))
                throw new IOException("Офлайн-копия доступна только для публичных сайтов.");
        }
        HttpsURLConnection c=(HttpsURLConnection)url.toURL().openConnection(Proxy.NO_PROXY);
        try{
            int ms=(int)Math.max(1,Math.min(4000,TimeUnit.NANOSECONDS.toMillis(end-System.nanoTime())));
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(ms);c.setReadTimeout(ms);c.setUseCaches(false);
            c.setRequestProperty("Accept-Encoding","identity");
            c.setRequestProperty("User-Agent","CreatorApp/0.2 (public offline copy)");
            if(c.getResponseCode()!=200)throw new IOException("Страница или ресурс недоступны без входа или требуют перенаправления.");
            String cache=Optional.ofNullable(c.getHeaderField("Cache-Control")).orElse("").toLowerCase(Locale.ROOT);
            if(cache.matches("(?s).*\\b(?:no-store|private)\\b.*")||c.getHeaderField("WWW-Authenticate")!=null||Optional.ofNullable(c.getHeaderField("Vary")).orElse("").toLowerCase(Locale.ROOT).contains("cookie"))
                throw new IOException("Сайт запрещает сохранять эту страницу.");
            String type=Optional.ofNullable(c.getContentType()).orElse("");
            String mime=type.split(";")[0].trim().toLowerCase(Locale.ROOT);
            Matcher encoding=Pattern.compile("(?i)charset\\s*=\\s*['\"]?([a-z0-9._-]+)").matcher(type);
            if((mime.startsWith("text/")||mime.endsWith("javascript")||mime.endsWith("json"))&&encoding.find()&&!encoding.group(1).matches("(?i)(?:utf-?8|us-ascii|ascii)"))
                throw new IOException("Офлайн-копия поддерживает только текст в UTF-8.");
            if(!(mime.startsWith("image/")||mime.startsWith("font/")||mime.matches("(?:text/(?:html|css|javascript|plain|csv|tab-separated-values|xml)|application/(?:javascript|json|xml|wasm|font-woff|octet-stream))")))
                throw new IOException("Этот формат не сохраняется.");
            try(InputStream in=c.getInputStream()){
                ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[8192];
                for(int n;(n=in.read(buf))!=-1;){
                    if(out.size()+n>MAX_FILE||System.nanoTime()>=end)throw new IOException("Ресурс слишком большой или истекло время.");
                    out.write(buf,0,n);
                }
                return new Resource(mime,out.toByteArray());
            }
        }finally{c.disconnect();}
    }
    static List<String> refs(Resource r)throws IOException{
        List<String> out=new ArrayList<>();
        if(!r.mime.equals("text/html")&&!r.mime.equals("text/css")&&!r.mime.endsWith("javascript"))return out;
        String s=new String(r.body,StandardCharsets.UTF_8);
        if(r.mime.equals("text/html")){
            Matcher t=TAG.matcher(s);
            while(t.find()&&out.size()<256){
                Map<String,String> a=new HashMap<>();
                Matcher m=ATTR.matcher(t.group(2));
                while(m.find())a.put(m.group(1).toLowerCase(Locale.ROOT),m.group(2)!=null?m.group(2):m.group(3)!=null?m.group(3):m.group(4));
                String tag=t.group(1).toLowerCase(Locale.ROOT),rel=a.getOrDefault("rel","").toLowerCase(Locale.ROOT);
                if(tag.equals("input")&&"password".equalsIgnoreCase(a.get("type")))throw new IOException("Страница со входом не сохраняется для офлайна.");
                if(tag.equals("link")&&!rel.matches(".*\\b(?:stylesheet|icon|preload|modulepreload)\\b.*"))continue;
                String src=a.get(tag.equals("link")?"href":"src");if(src!=null)out.add(src);
                if(a.get("poster")!=null)out.add(a.get("poster"));
                String set=a.get("srcset");if(set!=null&&!set.startsWith("data:"))for(String item:set.split(","))if(out.size()<256)out.add(item.trim().split("\\s+")[0]);
            }
        }
        if(!r.mime.endsWith("javascript")){
            Matcher m=CSS.matcher(s);while(m.find()&&out.size()<256)out.add(m.group(1)!=null?m.group(1):m.group(2));
        }
        if(!r.mime.equals("text/css")){
            Matcher m=JS.matcher(s);while(m.find()&&out.size()<256)out.add(m.group(1));
        }
        return out;
    }
}
