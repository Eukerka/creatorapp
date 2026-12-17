package app.creator.studio;
import app.creator.pack.*;
import java.io.IOException;

final class OfflineCapture {
    private OfflineCapture(){}
    static OfflineSnapshot capture(Site site)throws IOException{return StaticCapture.capture(site);}
}
