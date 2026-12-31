package dhg.client;

import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.Properties;

/** Local preferences only. Match rules and teams are owned by the server. */
final class ClientConfig {
    private static final Gson JSON=new GsonBuilder().setPrettyPrinting().setStrictness(Strictness.STRICT).create();
    private static final System.Logger LOG=System.getLogger("Polaris Manhunt");
    private static final int VERSION=1;
    final Path file;
    private final Path legacy;
    private JsonObject document=new JsonObject();
    private boolean readOnly;
    String notice;

    ClientConfig(Path gameDir){
        Path config=gameDir.resolve("config");
        file=config.resolve("polaris-manhunt/client.json");
        legacy=config.resolve("diversityhunter-hud.properties");
    }

    private void warn(String message,Exception e){
        notice=message;
        LOG.log(System.Logger.Level.WARNING,message+" "+file,e);
    }

    // Keep the existing layout and migration code independent of the JSON format.
    Properties read(){
        Properties values=new Properties();
        try{
            if(Files.notExists(file)){
                if(!Files.notExists(legacy)){
                    try(var in=Files.newBufferedReader(legacy)){values.load(in);}
                    catch(IllegalArgumentException e){warn("旧配置格式有误，已保留原件",e);values.clear();}
                }
                return values;
            }
            try{
                var obj=JSON.fromJson(Files.readString(file),JsonObject.class);
                if(obj==null)throw new JsonParseException("Empty client.json");
                if(obj.has("schemaVersion") && !new JsonPrimitive(VERSION).equals(obj.get("schemaVersion"))){
                    readOnly=true;
                    warn("配置版本不兼容，仅读取默认值",new JsonParseException("Unsupported schemaVersion"));
                    return values;
                }
                for(String section:new String[]{"appearance","compass","xaero"}){
                    if(obj.has(section) && !obj.get(section).isJsonObject())
                        throw new JsonParseException("Expected object for "+section);
                }
                document=obj;
                readSection(values,"appearance","");
                readSection(values,"compass","compass.");
                readSection(values,"xaero","xaero.");
            }catch(JsonParseException e){
                Path backup=Files.createTempFile(file.getParent(),"client-invalid-",".json");
                Files.copy(file,backup,StandardCopyOption.REPLACE_EXISTING);
                warn("配置损坏，已备份并恢复默认",e);
            }
        }catch(IOException | SecurityException e){
            readOnly=true;
            warn("无法读取配置，已暂停写入",e);
        }
        return values;
    }
    private void readSection(Properties values,String name,String prefix){
        if(document.get(name) instanceof JsonObject section){
            for(var entry:section.entrySet()){
                if(entry.getValue() instanceof JsonPrimitive value)
                    values.setProperty(prefix+entry.getKey(),value.getAsString());
            }
        }
    }
    boolean needsCreation(){return !readOnly && document.isEmpty();}

    boolean write(Properties values){
        if(readOnly)return false;
        document.addProperty("schemaVersion",VERSION);
        writeSection(values,"appearance","");
        writeSection(values,"compass","compass.");
        writeSection(values,"xaero","xaero.");
        try{
            Path dir=Files.createDirectories(file.getParent());
            Path tmp=Files.createTempFile(dir,"client-",".tmp");
            try{
                Files.writeString(tmp,JSON.toJson(document)+"\n");
                try{Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
                catch(AtomicMoveNotSupportedException e){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}
            }finally{Files.deleteIfExists(tmp);}
            return true;
        }catch(IOException | SecurityException e){
            warn("无法保存本机偏好",e);
            return false;
        }
    }
    private void writeSection(Properties values,String name,String prefix){
        JsonObject section=document.get(name) instanceof JsonObject existing?existing:new JsonObject();
        if(name.equals("compass")){
            // Resetting the layout must also remove old detached positions.
            for(String key:new String[]{"position","players.position","players.size"})section.remove(key);
        }
        for(String key:new java.util.TreeSet<>(values.stringPropertyNames())){
            if(!key.startsWith(prefix) || prefix.isEmpty() && key.contains("."))continue;
            String field=key.substring(prefix.length()),v=values.getProperty(key);
            if(v.equals("true") || v.equals("false"))section.addProperty(field,Boolean.parseBoolean(v));
            else if(field.equals("size") || field.equals("players.size") || field.equals("opacity"))
                section.addProperty(field,Integer.parseInt(v));
            else section.addProperty(field,v);
        }
        document.add(name,section);
    }
}
