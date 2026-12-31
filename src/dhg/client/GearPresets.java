package dhg.client;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Local per-instance loadouts. A display name is never used as a file path. */
final class GearPresets {
    record Saved(String name,String items,String effects){}
    private final Path file;
    private final String prefix;
    GearPresets(Path config,boolean hunter){
        this.file=config.resolve("diversityhunter-presets.properties");
        prefix=hunter?"hunter.":"runner.";
    }
    private Properties read() throws IOException{
        var values=new Properties();
        if(Files.exists(file)){
            try(var in=Files.newBufferedReader(file)){values.load(in);}
            catch(IllegalArgumentException e){throw new IOException("Invalid presets",e);}
        }
        return values;
    }
    List<Saved> list() throws IOException{
        var values=read();
        var saved=new ArrayList<Saved>();
        for(var key:values.stringPropertyNames()){
            if(!key.startsWith(prefix))continue;
            String data=values.getProperty(key);
            int separator=data.indexOf('|');
            if(separator<0)throw new IOException("Malformed preset");
            saved.add(new Saved(key.substring(prefix.length()),data.substring(0,separator),data.substring(separator+1)));
        }
        saved.sort(Comparator.comparing(Saved::name,String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(saved);
    }
    void save(Saved preset,boolean replace) throws IOException{
        var values=read();
        String key=prefix+preset.name();
        if(preset.name().isBlank() || preset.name().length()>20 || preset.items().length()>400 || preset.effects().length()>400
                || preset.items().contains("|") || preset.effects().contains("|"))throw new IllegalArgumentException("预设内容无效");
        if(values.containsKey(key) && !replace)throw new FileAlreadyExistsException(key);
        values.setProperty(key,preset.items()+"|"+preset.effects());
        write(values);
    }
    void remove(String name) throws IOException{
        var values=read();
        if(values.remove(prefix+name)!=null)write(values);
    }
    private void write(Properties values) throws IOException{
        Files.createDirectories(file.getParent());
        Path temp=Files.createTempFile(file.getParent(),".dhg-presets-",".tmp");
        try{
            try(var out=Files.newBufferedWriter(temp)){values.store(out,dhg.Brand.NAME+" loadouts");}
            try{Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(temp);}
    }
}
