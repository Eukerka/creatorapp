package app.creator.studio;

import java.util.*;
import java.util.regex.*;

/** The only form of CSS emitted by the visual editor. No URL, import, script or arbitrary selector. */
final class ColorRules {
    private static final String SEL="html(?:>[a-z][a-z0-9-]*:nth-child\\([1-9][0-9]{0,4}\\)){0,16}";
    private static final Pattern SELECTOR=Pattern.compile(SEL);
    private static final Pattern PROPERTY=Pattern.compile("color|background-color|border-color");
    private static final Pattern VALUE=Pattern.compile("#(?:[0-9a-f]{6}|[0-9a-f]{8})");
    private static final Pattern RULE=Pattern.compile("("+SEL+")\\{(color|background-color|border-color):(#(?:[0-9a-f]{6}|[0-9a-f]{8})) !important;\\}");
    static final int MAX_RULES=48, MAX_LENGTH=16384;
    private final Map<String,String> values=new LinkedHashMap<>();
    static boolean selector(String s){return s!=null&&s.length()<=300&&SELECTOR.matcher(s).matches();}
    boolean put(String selector,String prop,String value){
        if(!selector(selector)||prop==null||!PROPERTY.matcher(prop).matches()||value==null||!VALUE.matcher(value).matches())return false;
        String key=selector+"|"+prop;
        if(!values.containsKey(key)&&(values.size()>=MAX_RULES||css().length()+key.length()+value.length()+20>MAX_LENGTH))return false;
        values.put(key,value);return true;
    }
    void remove(String selector,String prop){values.remove(selector+"|"+prop);}
    void clear(){values.clear();}
    int size(){return values.size();}
    void read(String data){
        if(data==null||data.length()>MAX_LENGTH)return;
        for(String line:data.split("\n")){Matcher m=RULE.matcher(line);if(m.matches())put(m.group(1),m.group(2),m.group(3));}
    }
    String css(){
        StringBuilder b=new StringBuilder();for(Map.Entry<String,String> r:values.entrySet()){
            int p=r.getKey().lastIndexOf('|');b.append(r.getKey(),0,p).append('{').append(r.getKey().substring(p+1)).append(':').append(r.getValue()).append(" !important;}\n");
        }
        return b.toString();
    }
}
