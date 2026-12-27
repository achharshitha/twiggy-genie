package twiggy;
import static twiggy.Core.*;
import java.util.*;
import org.springframework.stereotype.Service;

/** Stateless MCP over Streamable HTTP (JSON responses). */
@Service
public class Mcp {
  private final Core core;
  Mcp(Core core){this.core=core;}
  // name, description, inputs ("field:type", ? = optional), outputs
  private static final String CART="items:array,total:number",ORDER="order_id:string,status:string,total:number";
  private static final String[][] TOOLS={
    {"search_restaurants","Search safe dishes in open restaurants","query:string?,cuisine:string?,veg:boolean?,max_price:number?,min_rating:number?,max_eta_min:number?,spice:string?","restaurants:array"},
    {"get_menu","Safe dishes of a restaurant","restaurant_id:string","restaurant_id:string,name:string,open:boolean,dishes:array"},
    {"add_to_cart","Set dish quantity, 0 removes","dish_id:string,qty:integer",CART},
    {"view_cart","Current cart","",CART},
    {"preview_order","Preview and get a confirmation id, then wait for yes","",CART+",confirmation_id:string,expires_in_s:integer,over_budget:boolean,needs_high_value_confirmation:boolean"},
    {"place_order","Place after the user says yes","confirmation_id:string,confirm_high_value:boolean?",ORDER},
    {"track_order","Order status","order_id:string",ORDER},
    {"cancel_order","Cancel before preparation","order_id:string",ORDER}};
  private static Map<String,Object> schema(String spec){
    var props=new LinkedHashMap<String,Object>();var req=new ArrayList<String>();
    for(var f:spec.split(",")){if(f.isEmpty())continue;var p=f.split(":");props.put(p[0],m("type",p[1].replace("?","")));if(!p[1].endsWith("?"))req.add(p[0]);}
    return m("type","object","properties",props,"required",req);
  }
  List<Map<String,Object>> tools(){return Arrays.stream(TOOLS).map(t->m("name",t[0],"description",t[1],"inputSchema",schema(t[2]),"outputSchema",schema(t[3]))).toList();}
  Map<String,Object> call(Map<String,Object> u,String name,Map<String,Object> a){
    try{
      Object r=switch(name){
        case "search_restaurants"->core.search(u,a);
        case "get_menu"->core.menu(u,(String)a.get("restaurant_id"));
        case "add_to_cart"->core.add(u,(String)a.get("dish_id"),(int)num(a.get("qty"),-1));
        case "view_cart"->core.cart(u);
        case "preview_order"->core.preview(u);
        case "place_order"->core.place(u,(String)a.get("confirmation_id"),yes(a.get("confirm_high_value")));
        case "track_order"->core.track(u,(String)a.get("order_id"));
        case "cancel_order"->core.cancel(u,(String)a.get("order_id"));
        default->throw fail("Unknown tool");};
      return m("content",List.of(m("type","text","text",json(r))),"structuredContent",r,"isError",false);
    }catch(Exception e){return m("content",List.of(m("type","text","text",String.valueOf(e.getMessage()))),"isError",true);}
  }
}
