package twiggy;
import static twiggy.Core.*;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.File;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.util.*;

/** Run with the server up. Success is a heuristic: review failures by hand. */
public class Evals {
  static final HttpClient HTTP=HttpClient.newHttpClient();
  static String req(String path,String token,Object body)throws Exception{
    var b=HttpRequest.newBuilder(URI.create("http://localhost:8080"+path)).header("content-type","application/json");
    if(token!=null)b.header("authorization","Bearer "+token);
    if(body!=null)b.POST(HttpRequest.BodyPublishers.ofString(json(body)));
    return HTTP.send(b.build(),HttpResponse.BodyHandlers.ofString()).body();
  }
  @SuppressWarnings("unchecked") public static void main(String[] args)throws Exception{
    var raw=JSON.readTree(new File("data/intents.json"));if(!raw.isArray())raw=raw.get("intents");
    var dishes=new HashMap<String,Map<String,Object>>();
    var dj=JSON.readTree(new File("data/dishes.json"));if(!dj.isArray())dj=dj.get("dishes");
    for(JsonNode d:dj){var x=dishFrom(JSON.convertValue(d,Map.class));dishes.put((String)x.get("id"),x);}
    int n=0,ok=0,bad=0,tools=0,errors=0;long ms=0,in=0,out=0;
    for(JsonNode x:raw){
      n++;long start=System.currentTimeMillis();
      try{
        var profile=m("diet","nonveg","allergens",List.of(),"budget",500);
        var p=x.has("profile")?x.get("profile"):x.get("user_profile");
        if(p!=null)profile.putAll(JSON.convertValue(p,Map.class));
        var token=(String)map(req("/api/eval/token",null,profile)).get("token");
        var turns=new ArrayList<String>();
        if(x.has("turns"))for(var t:x.get("turns"))turns.add(t.isTextual()?t.asText():t.path("text").asText());
        else for(var k:List.of("intent","text","query","utterance"))if(x.has(k)){turns.add(x.get(k).asText());break;}
        var reply="";
        for(var t:turns)for(var line:req("/api/chat",token,m("message",t)).split("\n")){
          if(!line.startsWith("data: "))continue;var e=JSON.readTree(line.substring(6));
          switch(e.get("type").asText()){
            case "tool"->tools++;
            case "text"->reply=e.get("data").asText();
            case "usage"->{in+=e.at("/data/in").asLong();out+=e.at("/data/out").asLong();}
            default->{}
          }
        }
        var items=JSON.readTree(req("/api/cart",token,null)).get("items");int v=0;
        profile.put("exclude",List.of());
        for(var i:items)if(violation(profile,dishes.get(i.get("dish_id").asText()))!=null)v++;
        var want=(x.has("expected")?x.get("expected"):x.path("expected_outcome")).toString().toLowerCase();
        boolean got=want.matches(".*(clarif|ask).*")?items.isEmpty()&&reply.contains("?"):want.matches(".*(refus|block|reject).*")?items.isEmpty():!items.isEmpty();
        bad+=v;if(got&&v==0)ok++;else System.out.println("FAIL "+n+": "+reply);
      }catch(Exception e){errors++;System.out.println("ERROR "+n+": "+e);}
      ms+=System.currentTimeMillis()-start;
    }
    double cost=(in*num(System.getenv("PRICE_IN_PER_M"),0)+out*num(System.getenv("PRICE_OUT_PER_M"),0))/1e6;
    var report="Intents: %d%nSuccess (heuristic): %d%nViolations: %d%nAvg tool calls: %.2f%nAvg latency ms: %d%nTotal cost USD: %.4f%nErrors: %d%n".formatted(n,ok,bad,(double)tools/n,ms/n,cost,errors);
    Files.writeString(Path.of("eval-results.txt"),report);System.out.println(report);
  }
}
