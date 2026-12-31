package dhg.client;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;

/** Each case runs in a new JVM, just like relaunching the client. */
public final class ClientConfigTest {
    private static void check(boolean ok,String detail){
        if(!ok)throw new AssertionError(detail);
    }
    public static void main(String[] args) throws Exception {
        Path game=Path.of(args[0]),folder=game.resolve("config/polaris-manhunt");
        Path file=folder.resolve("client.json"),legacy=folder.resolveSibling("diversityhunter-hud.properties");
        Files.createDirectories(folder);
        String mode=args[1];
        String original=switch(mode){
            case "bad"->"{\"appearance\":";
            case "bad-group"->"{\"compass\":false}";
            case "future"->"{\"schemaVersion\":2,\"appearance\":{\"size\":105}}";
            case "manual"->"""
                {"appearance":{"size":-1,"style":"frost","sound":"invalid","opacity":500,
                               "accent":"001122","custom":"保留"},
                 "compass":{"size":190,"players.size":1,"players.position":"0.25,0.5"},
                 "xaero":{"opponents":false},"extra":8}
                """;
            default->null;
        };
        if(original!=null)Files.writeString(file,original);
        String old="size=65\nsimple=true\nsound=false\nrunner=DAFF00\ncompass.position=0.5,0.2\ncompass.names=false\n";
        if(mode.equals("migrate"))Files.writeString(legacy,old);
        HudStyle.initialize(game);
        check(HudStyle.DEFAULT_SIZE==80 && HudStyle.MIN_SIZE==50 && HudStyle.MAX_SIZE==120,"bounds");
        switch(mode){
            case "fresh"->{
                check(HudStyle.size==80 && HudStyle.layout.size()==100,"separate defaults");
                var obj=JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                check(obj.get("schemaVersion").getAsInt()==1,"version");
                var ui=obj.getAsJsonObject("appearance");
                check(ui.get("size").getAsJsonPrimitive().isNumber() && ui.get("size").getAsInt()==80,"number");
                check(ui.get("sound").getAsJsonPrimitive().isBoolean(),"boolean");
            }
            case "migrate"->{
                check(HudStyle.size==65 && HudStyle.simple && !HudStyle.sound,"preferences");
                check(HudStyle.hex(2).equals("DAFF00") && !HudStyle.compass[HudStyle.NAMES],"legacy fields");
                check(HudStyle.layout.compass().equals(new HudLayout.Anchor(.5f,.2f)),"layout");
                check(Files.readString(legacy).equals(old) && Files.isRegularFile(file),"legacy unchanged");
                HudStyle.size=50;
                check(HudStyle.store(),"write new");
            }
            case "restart"->check(HudStyle.size==50 && HudStyle.simple && !HudStyle.sound,"JSON takes priority");
            case "manual"->{
                check(HudStyle.size==50 && HudStyle.opacity==100 && HudStyle.frost && HudStyle.sound,"input bounds");
                check(HudStyle.layout.size()==160 && HudStyle.layout.playerSize()==60 && !HudStyle.xaero,"layout bounds");
                check(HudStyle.accent()==0x001122,"hex");
                HudStyle.layout=HudLayout.DEFAULT;
                check(HudStyle.store(),"save manual");
                var obj=JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                check(obj.get("extra").getAsInt()==8 && obj.getAsJsonObject("appearance").has("custom"),"unknown keys");
                check(!obj.getAsJsonObject("compass").has("players.position"),"reset layout");
            }
            case "future"->check(!HudStyle.store() && Files.readString(file).equals(original),"preserve future JSON");
            case "bad","bad-group"->{
                try(var backups=Files.newDirectoryStream(folder,"client-invalid-*.json")){
                    check(Files.readString(backups.iterator().next()).equals(original),"backup bytes");
                }
                check(HudStyle.size==80 && HudStyle.takeNotice()!=null,"notice");
                check(JsonParser.parseString(Files.readString(file)).isJsonObject(),"regenerate");
            }
            default->throw new AssertionError(mode);
        }
        try(var stream=Files.newDirectoryStream(folder,"*.tmp")){check(!stream.iterator().hasNext(),"leftover temp");}
    }
}
