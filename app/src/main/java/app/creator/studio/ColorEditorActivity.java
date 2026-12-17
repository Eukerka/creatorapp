package app.creator.studio;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.Bundle;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.net.URI;
import java.util.Locale;
import java.util.regex.*;

public final class ColorEditorActivity extends Activity {
    private static final String[] PROPS={"color","background-color","border-color"};
    // No bridge is exposed to the page. Return only a bounded structural selector and computed color.
    private static final String PICK="(()=>{if(window.__creatorPickInstalled)return;window.__creatorPickInstalled=true;window.__creatorSel=n=>{let p=[];for(let i=0;n&&n!==document.documentElement&&i<17;i++){let tag=n.localName;if(!/^[a-z][a-z0-9-]*$/.test(tag)||!n.parentElement)return null;p.unshift(tag+':nth-child('+ (Array.prototype.indexOf.call(n.parentElement.children,n)+1)+')');n=n.parentElement}return n===document.documentElement&&p.length<=16?['html',...p].join('>'):null};document.addEventListener('click',e=>{if(!window.__creatorPickMode)return;e.preventDefault();e.stopImmediatePropagation();let n=e.target;if(!(n instanceof Element))return;let p=window.__creatorSel(n);if(!p)return;let s=getComputedStyle(n);window.__creatorPicked=[p,s.color,s.backgroundColor,s.borderTopColor]},true)})()";
    private final ColorRules rules=new ColorRules();
    private WebView web;
    private URI origin;
    private TextView hint;
    private boolean picking=true;
    private int epoch;
    private static String extra(Intent i,String k,String alt){String v=i.getStringExtra(k);return v==null?i.getStringExtra(alt):v;}
    private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private boolean same(String s){try{URI u=new URI(s);return "https".equalsIgnoreCase(u.getScheme())&&u.getUserInfo()==null&&origin.getHost().equalsIgnoreCase(u.getHost())&&(u.getPort()<0?443:u.getPort())==(origin.getPort()<0?443:origin.getPort());}catch(Exception e){return false;}}
    private Button btn(LinearLayout row,String text,Runnable run){
        Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setTextSize(13);b.setMinHeight(dp(48));b.setOnClickListener(v->run.run());row.addView(b,new LinearLayout.LayoutParams(0,dp(52),1));return b;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);String address=extra(getIntent(),"site_url","url");
        try{origin=new URI(address);if(origin.getHost()==null||!same(address))throw new Exception();}catch(Exception ignored){finish();return;}
        rules.read(state==null?extra(getIntent(),"site_css","css"):state.getString("css"));
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(12),dp(8),dp(12),0);setContentView(root);
        root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(dp(12)+i.getSystemWindowInsetLeft(),dp(8)+i.getSystemWindowInsetTop(),dp(12)+i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
        TextView title=new TextView(this);title.setText("Цвета сайта");title.setTextSize(22);title.setTypeface(null,Typeface.BOLD);title.setPadding(dp(8),dp(6),dp(8),0);root.addView(title);
        hint=new TextView(this);hint.setPadding(dp(8),dp(8),dp(8),dp(8));hint.setText("Коснись элемента, чтобы изменить цвет.");root.addView(hint);
        LinearLayout row=new LinearLayout(this);root.addView(row);final Button[] toggle=new Button[1];
        toggle[0]=btn(row,"Навигация",()->{picking=!picking;toggle[0].setText(picking?"Навигация":"Выбор цвета");hint.setText(picking?"Коснись элемента сайта":"Ссылки активны, цвета не меняются");update();});
        btn(row,"Сбросить",()->new AlertDialog.Builder(this).setMessage("Сбросить цвета?").setNegativeButton("Отмена",null).setPositiveButton("Сбросить",(d,w)->{rules.clear();update();}).show());
        btn(row,"Готово",()->{String value=rules.css();setResult(RESULT_OK,new Intent().putExtra("site_css",value).putExtra("css",value));finish();});
        web=new WebView(this);root.addView(web,new LinearLayout.LayoutParams(-1,0,1));
        WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setAllowFileAccessFromFileURLs(false);s.setAllowUniversalAccessFromFileURLs(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setSafeBrowsingEnabled(true);
        s.setSaveFormData(false);s.setSavePassword(false);web.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){return r.isForMainFrame()&&!same(r.getUrl().toString());}
            @Override public void onPageStarted(WebView w,String u,Bitmap f){epoch++;if(!same(u))w.stopLoading();}
            @Override public void onPageFinished(WebView w,String u){if(same(u))update();}
        });
        web.setOnTouchListener((v,e)->{if(picking&&e.getActionMasked()==MotionEvent.ACTION_UP){
            final int at=epoch;web.postDelayed(()->{if(web==null||at!=epoch||!same(web.getUrl()))return;
                web.evaluateJavascript("(()=>{let p=window.__creatorPicked;window.__creatorPicked=null;return p||null})()",v2->{if(at==epoch&&!isFinishing()&&picking)selected(v2);});
            },140);
        }return false;});
        web.loadUrl(address);
    }
    private void update(){
        if(web==null||!same(web.getUrl()))return;
        web.evaluateJavascript(PICK+";window.__creatorPickMode="+picking+";(()=>{let x=document.querySelector('style[data-creator-colors]');if(!x){x=document.createElement('style');x.setAttribute('data-creator-colors','');(document.head||document.documentElement).appendChild(x)}x.textContent="+JSONObject.quote(rules.css())+"})()",null);
    }
    private void selected(String v){
        try{JSONArray a=new JSONArray(v);String selector=a.getString(0);if(!ColorRules.selector(selector))return;
            new AlertDialog.Builder(this).setTitle("Какой цвет изменить?").setItems(new String[]{"Текст","Фон","Граница"},(d,n)->picker(selector,PROPS[n],a.optString(n+1))).setNegativeButton("Отмена",null).show();
        }catch(Exception ignored){}
    }
    private void apply(String selector,String prop,String initial,String value,boolean all){
        if(!rules.put(selector,prop,value)){Toast.makeText(this,"Лимит цветов достигнут",Toast.LENGTH_SHORT).show();return;}
        if(!all||web==null||!same(web.getUrl())){hint.setText("Цвет сохранён · "+rules.size());update();return;}
        // Read only CSS properties and structural paths. Never inspect DOM text, values or credentials.
        int at=epoch;String cssProperty=prop.equals("border-color")?"border-top-color":prop;
        String js="(()=>{let result=[];for(let n of Array.from(document.querySelectorAll('*')).slice(0,2500)){if(getComputedStyle(n).getPropertyValue("+JSONObject.quote(cssProperty)+")==="+JSONObject.quote(initial)+"){let p=window.__creatorSel(n);if(p)result.push(p);if(result.length>=48)break}}return result})()";
        web.evaluateJavascript(js,v->{if(at!=epoch||isFinishing())return;
            try{JSONArray a=new JSONArray(v);for(int j=0;j<a.length()&&j<48;j++)rules.put(a.getString(j),prop,value);}catch(Exception ignored){}
            hint.setText("Цвета сохранены · "+rules.size());update();
        });
    }
    private void picker(String selector,String prop,String initial){
        int[] rgb={140,110,220,255};Matcher m=Pattern.compile("rgba?\\((\\d+),\\s*(\\d+),\\s*(\\d+)(?:,\\s*([0-9.]+))?\\)").matcher(initial);
        if(m.matches())try{for(int j=0;j<3;j++)rgb[j]=Math.min(255,Integer.parseInt(m.group(j+1)));if(m.group(4)!=null)rgb[3]=Math.min(255,Math.round(Float.parseFloat(m.group(4))*255));}catch(RuntimeException ignored){}
        float[] hsv=new float[3];Color.RGBToHSV(rgb[0],rgb[1],rgb[2],hsv);int[] alpha={rgb[3]};
        LinearLayout body=new LinearLayout(this);body.setOrientation(1);body.setPadding(dp(24),dp(12),dp(24),dp(12));
        View swatch=new View(this);body.addView(swatch,new LinearLayout.LayoutParams(-1,dp(36)));
        TextView hex=new TextView(this);hex.setPadding(0,dp(6),0,dp(8));body.addView(hex);
        int[] current={Color.HSVToColor(alpha[0],hsv)};
        Runnable preview=()->{current[0]=Color.HSVToColor(alpha[0],hsv);swatch.setBackgroundColor(current[0]);hex.setText(hex(current[0]));};
        SatValue area=new SatValue(hsv,preview);body.addView(area,new LinearLayout.LayoutParams(-1,dp(172)));
        TextView h=new TextView(this);h.setText("Оттенок");body.addView(h);
        SeekBar hue=new SeekBar(this);hue.setMax(359);hue.setProgress((int)hsv[0]);hue.setContentDescription("Оттенок");body.addView(hue);
        hue.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int i,boolean user){hsv[0]=i;area.invalidate();preview.run();}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});
        TextView al=new TextView(this);al.setText("Непрозрачность");body.addView(al);SeekBar opacity=new SeekBar(this);opacity.setMax(255);opacity.setProgress(alpha[0]);opacity.setContentDescription("Непрозрачность");body.addView(opacity);
        opacity.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int i,boolean user){alpha[0]=i;preview.run();}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}});
        CheckBox all=new CheckBox(this);all.setText("Заменить совпадающие цвета на странице");body.addView(all);preview.run();
        ScrollView scroll=new ScrollView(this);scroll.addView(body);
        new AlertDialog.Builder(this).setTitle("Выбери цвет").setView(scroll).setNegativeButton("Отмена",null).setNeutralButton("Убрать",(d,w)->{rules.remove(selector,prop);update();}).setPositiveButton("Применить",(d,w)->apply(selector,prop,initial,hex(current[0]),all.isChecked())).show();
    }
    private static String hex(int c){return String.format(Locale.ROOT,"#%02x%02x%02x%02x",Color.red(c),Color.green(c),Color.blue(c),Color.alpha(c));}
    private final class SatValue extends View {
        final float[] hsv;final Runnable changed;final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);final float[] hue=new float[3];
        SatValue(float[] h,Runnable change){super(ColorEditorActivity.this);hsv=h;changed=change;setContentDescription("Насыщенность и яркость");setClickable(true);}
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;hue[0]=hsv[0];hue[1]=hue[2]=1;
            paint.setShader(new LinearGradient(0,0,w,0,Color.WHITE,Color.HSVToColor(hue),Shader.TileMode.CLAMP));paint.setStyle(Paint.Style.FILL);c.drawRect(0,0,w,h,paint);
            paint.setShader(new LinearGradient(0,0,0,h,Color.TRANSPARENT,Color.BLACK,Shader.TileMode.CLAMP));c.drawRect(0,0,w,h,paint);paint.setShader(null);paint.setStyle(Paint.Style.STROKE);
            float x=Math.max(dp(7),Math.min(w-dp(7),hsv[1]*w)),y=Math.max(dp(7),Math.min(h-dp(7),(1-hsv[2])*h));
            paint.setStrokeWidth(dp(3));paint.setColor(Color.BLACK);c.drawCircle(x,y,dp(8),paint);paint.setStrokeWidth(dp(1));paint.setColor(Color.WHITE);c.drawCircle(x,y,dp(8),paint);
        }
        @Override public boolean onTouchEvent(MotionEvent e){if(e.getActionMasked()==MotionEvent.ACTION_DOWN||e.getActionMasked()==MotionEvent.ACTION_MOVE||e.getActionMasked()==MotionEvent.ACTION_UP){
            getParent().requestDisallowInterceptTouchEvent(true);hsv[1]=Math.max(0,Math.min(1,e.getX()/Math.max(1,getWidth())));hsv[2]=1-Math.max(0,Math.min(1,e.getY()/Math.max(1,getHeight())));invalidate();changed.run();if(e.getActionMasked()==MotionEvent.ACTION_UP)performClick();return true;}return e.getActionMasked()==MotionEvent.ACTION_CANCEL;}
        @Override public boolean performClick(){super.performClick();return true;}
    }
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("css",rules.css());}
    @Override protected void onDestroy(){if(web!=null){web.stopLoading();ViewParent parent=web.getParent();if(parent instanceof ViewGroup)((ViewGroup)parent).removeView(web);web.destroy();web=null;}super.onDestroy();}
}
