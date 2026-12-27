package twiggy;
import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.Test;
class GuardTest {
  @Test void blocksAllergen(){assertNotNull(Core.violation(Core.m("diet","veg","allergens",List.of("peanuts")),Core.m("veg",true,"known",true,"allergens",List.of("peanut"))));}
  @Test void blocksNonVeg(){assertNotNull(Core.violation(Core.m("diet","veg"),Core.m("veg",false)));}
  @Test void onlyPlainYes(){assertTrue(Agent.isYes("yes"));assertFalse(Agent.isYes("yes but make it two"));}
}
