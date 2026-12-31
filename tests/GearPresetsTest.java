package dhg.client;

import java.nio.file.Files;
import java.nio.file.FileAlreadyExistsException;
import java.util.List;
import dhg.client.GearPresets.Saved;

public final class GearPresetsTest {
    public static void main(String[] args) throws Exception {
        var directory=Files.createTempDirectory("dhg-presets-");
        try {
            var hunters=new GearPresets(directory,true);
            var runners=new GearPresets(directory,false);
            var a=new Saved("夜行 / 第一套","stone_sword*1,,,ender_pearl*16","speed*2*432000");
            var b=new Saved(a.name(),"bread*12","haste*1*60");
            var c=new Saved("空白","","");
            hunters.save(a,false);
            hunters.save(c,false);
            runners.save(b,false);
            if(!new GearPresets(directory,true).list().containsAll(List.of(a,c)))throw new AssertionError("reload");
            if(!runners.list().equals(List.of(b)))throw new AssertionError("team isolation");
            try {hunters.save(b,false);throw new AssertionError("accidental overwrite");}
            catch(FileAlreadyExistsException expected){}
            hunters.save(b,true);
            hunters.remove(c.name());
            if(!hunters.list().equals(List.of(b)))throw new AssertionError("replace");
            hunters.remove(b.name());
            if(!hunters.list().isEmpty() || !runners.list().equals(List.of(b)))throw new AssertionError("remove");
            for(var bad:List.of(new Saved(" ","",""),new Saved("a","a".repeat(401),""),new Saved("b","","|"))){
                try {runners.save(bad,true);throw new AssertionError("invalid input");}
                catch(IllegalArgumentException expected){}
            }
            if(!runners.list().equals(List.of(b)))throw new AssertionError("invalid write corrupted file");
            System.out.println("GearPresetsTest passed");
        } finally {
            Files.deleteIfExists(directory.resolve("diversityhunter-presets.properties"));
            Files.deleteIfExists(directory);
        }
    }
}
