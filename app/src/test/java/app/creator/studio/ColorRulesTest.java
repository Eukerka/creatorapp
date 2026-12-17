package app.creator.studio;
import org.junit.Test;
import static org.junit.Assert.*;

public class ColorRulesTest {
  @Test public void validRulesRoundTripAndReplace() {
    ColorRules r = new ColorRules();
    String s="html>body:nth-child(2)>div:nth-child(1)";
    assertTrue(r.put(s,"background-color","#8363df"));
    assertTrue(r.put(s,"color","#e6deffff"));
    String css=r.css();
    ColorRules next=new ColorRules();next.read(css);assertEquals(css,next.css());
    assertTrue(next.put(s,"color","#ffffff"));assertEquals(2,next.size());assertFalse(next.css().contains("#e6deffff"));
  }
  @Test public void hostileSelectorsValuesAndPropertiesRejected() {
    ColorRules r=new ColorRules();
    assertFalse(r.put("html}*{background:url(https://example.com)","color","#123456"));
    assertFalse(r.put("html","background-image","#123456"));
    assertFalse(r.put("html","background-color","red; background:url(https://example.com)"));
    r.read("@import url(https://example.com);\nhtml{color:#123456 !important;}\nhtml{color:#111111 !important;}body{color:red}");
    assertEquals("html{color:#123456 !important;}\n",r.css());
  }
  @Test public void limitedRuleCount() {
    ColorRules r=new ColorRules();
    for(int i=1;i<=ColorRules.MAX_RULES;i++)assertTrue(r.put("html>div:nth-child("+i+")","color","#123456"));
    assertFalse(r.put("html>div:nth-child(999)","color","#123456"));
    assertTrue(r.css().length()<=ColorRules.MAX_LENGTH);
  }
}
