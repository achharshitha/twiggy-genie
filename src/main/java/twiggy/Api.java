package twiggy;
import static twiggy.Core.*;
import jakarta.servlet.http.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class Api {
  private final Core core;private final Mcp mcp;private final Agent agent;
  Api(Core c,Mcp m,Agent a){core=c;mcp=m;agent=a;}
  private Map<String,Object> user(String auth){
    var u=auth==null?null:core.user(auth.replaceFirst("^Bearer ",""));
    if(u==null)throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);return u;
  }
  @ExceptionHandler(IllegalArgumentException.class) ResponseEntity<Object> bad(Exception e){return ResponseEntity.badRequest().body(m("error",e.getMessage()));}
  @PostMapping("/api/signup") Object signup(@RequestBody Map<String,Object> b){return m("token",core.signup((String)b.get("email"),(String)b.get("password"),b));}
  @PostMapping("/api/login") Object login(@RequestBody Map<String,Object> b){return m("token",core.login((String)b.get("email"),(String)b.get("password")));}
  @PostMapping("/api/eval/token") Object evalToken(@RequestBody Map<String,Object> p){var id=UUID.randomUUID().toString();return m("token",core.signup("eval-"+id+"@test",id,p));}
  @GetMapping("/api/restaurants") Object search(@RequestHeader(value="Authorization",required=false) String a,@RequestParam Map<String,Object> f){return core.search(user(a),f);}
  @GetMapping("/api/restaurants/{id}/menu") Object menu(@RequestHeader(value="Authorization",required=false) String a,@PathVariable("id") String id){return core.menu(user(a),id);}
  @GetMapping("/api/cart") Object cart(@RequestHeader(value="Authorization",required=false) String a){return core.cart(user(a));}
  @PostMapping("/api/cart") Object add(@RequestHeader(value="Authorization",required=false) String a,@RequestBody Map<String,Object> b){return core.add(user(a),(String)b.get("dish_id"),(int)num(b.get("qty"),-1));}
  @PostMapping("/api/orders/preview") Object preview(@RequestHeader(value="Authorization",required=false) String a){return core.preview(user(a));}
  @PostMapping("/api/orders") Object place(@RequestHeader(value="Authorization",required=false) String a,@RequestBody Map<String,Object> b){return core.place(user(a),(String)b.get("confirmation_id"),yes(b.get("confirm_high_value")));}
  @GetMapping("/api/orders/{id}") Object track(@RequestHeader(value="Authorization",required=false) String a,@PathVariable("id") String id){return core.track(user(a),id);}
  @PostMapping("/api/orders/{id}/cancel") Object cancel(@RequestHeader(value="Authorization",required=false) String a,@PathVariable("id") String id){return core.cancel(user(a),id);}

  @PostMapping("/api/chat") void chat(@RequestHeader(value="Authorization",required=false) String a,@RequestBody Map<String,Object> b,HttpServletResponse res)throws Exception{
    var u=user(a);res.setContentType("text/event-stream");res.setCharacterEncoding("UTF-8");var w=res.getWriter();
    java.util.function.BiConsumer<String,Object> emit=(t,d)->{w.write("data: "+json(m("type",t,"data",d))+"\n\n");w.flush();};
    try{agent.chat(u,String.valueOf(b.get("message")),emit);}catch(Exception e){emit.accept("text",String.valueOf(e.getMessage()));}
  }
  @SuppressWarnings("unchecked")
  @PostMapping("/mcp") ResponseEntity<Object> rpc(@RequestHeader(value="Authorization",required=false) String a,@RequestBody Map<String,Object> q){
    var u=user(a);
    if(q.get("id")==null)return ResponseEntity.accepted().build();
    var p=(Map<String,Object>)q.getOrDefault("params",Map.of());
    Object result=switch(String.valueOf(q.get("method"))){
      case "initialize"->m("protocolVersion","2025-06-18","capabilities",m("tools",m()),"serverInfo",m("name","twiggy","version","1.0"));
      case "ping"->m();
      case "tools/list"->m("tools",mcp.tools());
      case "tools/call"->mcp.call(u,(String)p.get("name"),(Map<String,Object>)p.getOrDefault("arguments",Map.of()));
      default->null;};
    var out=m("jsonrpc","2.0","id",q.get("id"));
    if(result==null)out.put("error",m("code",-32601,"message","Method not found"));else out.put("result",result);
    return ResponseEntity.ok(out);
  }
}
