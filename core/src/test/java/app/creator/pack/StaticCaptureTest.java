package app.creator.pack;
import org.junit.Test;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.Assert.*;

public class StaticCaptureTest {
  private static StaticCapture.Resource r(String type,String body){return new StaticCapture.Resource(type,body.getBytes(StandardCharsets.UTF_8));}
  @Test public void capturesRelativeCalculatorDependenciesAndSkipsExternal()throws Exception{
    Site s=new Site("https://example.com/calc/","Calculator");
    Map<String,StaticCapture.Resource> fixtures=new HashMap<>();
    List<String> fetched=new ArrayList<>();
    fixtures.put("/calc/",r("text/html","<link rel='stylesheet' href='a.css'><script type='module' src='main.js'></script><img src='https://other.invalid/private.png'><a href='help.html'>Help</a><a href='/account'>Account</a><a href='delete?x=1'>Delete</a>"));
    fixtures.put("/calc/a.css",r("text/css","@import 'b.css';.a{background:url(img.png)}"));
    fixtures.put("/calc/b.css",r("text/css",".a{color:red}"));
    fixtures.put("/calc/main.js",r("application/javascript","import { add } from './math.js'; fetch('./data.json'); fetch('/api/account');"));
    fixtures.put("/calc/help.html",r("text/html","<link rel=stylesheet href=a.css><script src=main.js></script><a href=./>Back</a>"));
    fixtures.put("/calc/data.json",r("application/json","{}"));
    fixtures.put("/calc/math.js",r("application/javascript","export const add=(a,b)=>a+b;"));
    fixtures.put("/calc/img.png",r("image/png","image"));
    OfflineSnapshot snap=StaticCapture.capture(s,u->{
      assertEquals("example.com",u.getHost());
      fetched.add(u.getPath());
      if(!fixtures.containsKey(u.getPath()))throw new IOException();
      return fixtures.get(u.getPath());
    });
    assertEquals(8,snap.fileCount());assertEquals(3,snap.omittedCount());
    assertTrue(new String(snap.assets().get("offline/index.tsv"),StandardCharsets.UTF_8).contains("/calc/math.js\tapplication/javascript\tfiles/"));
    assertTrue(fetched.indexOf("/calc/math.js")<fetched.indexOf("/calc/help.html"));
    assertTrue(s.offlineVariant().packageName.endsWith(".offline"));
  }
  @Test public void sharedScriptIsReadOnceButResolvesDataFromEachDocument()throws Exception{
    Site s=new Site("https://example.com/alpha/","Calculator");
    int[] scriptReads={0};
    OfflineSnapshot snap=StaticCapture.capture(s,u->{
      switch(u.getPath()) {
        case "/alpha/":
        case "/beta/":
          return r("text/html","<a href='/beta/'>Beta</a><script src='/shared.js'></script>");
        case "/shared.js":
          scriptReads[0]++;
          return r("application/javascript","fetch('rates.json?v=2'); fetch('write.json',{method:'POST'});");
        case "/alpha/rates.json":
        case "/beta/rates.json":
          assertEquals("v=2",u.getQuery());
          return r("application/json","{}");
        default: throw new AssertionError(u);
      }
    });
    String index=new String(snap.assets().get("offline/index.tsv"),StandardCharsets.UTF_8);
    assertTrue(index.contains("/alpha/rates.json?v=2\t"));
    assertTrue(index.contains("/beta/rates.json?v=2\t"));
    assertEquals(1,scriptReads[0]);
    assertEquals(5,snap.fileCount());
    assertEquals(0,snap.omittedCount());
  }
  @Test public void honorsRelativeSameOriginBase()throws Exception{
    Site s=new Site("https://example.com/","Calculator");
    OfflineSnapshot snap=StaticCapture.capture(s,u->{
      if(u.getPath().equals("/"))return r("text/html","<base href='/calc/'><script src='main.js'></script>");
      assertEquals("/calc/main.js",u.getPath());
      return r("application/javascript","window.answer=42;");
    });
    assertEquals(2,snap.fileCount());
  }
  @Test public void refusesPasswordPageAndRootQuery()throws Exception{
    try{StaticCapture.capture(new Site("example.com",""),u->r("text/html","<input type='password'>"));fail();}catch(IOException expected){}
    try{StaticCapture.capture(new Site("example.com/?token=secret",""),u->{fail("No fetch");return null;});fail();}catch(IOException expected){}
  }
}
