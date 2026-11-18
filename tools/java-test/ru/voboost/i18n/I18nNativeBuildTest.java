package ru.voboost.i18n;
import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
class I18nNativeBuildTest {
 private final Path agents=Path.of("/project/voboost-agents"),inject=Path.of("/project/voboost-inject"),llvm=Path.of("/toolchain/bin"),out=agents.resolve("build/i18n-native-test");
 @Test void buildsOnlyFeatureObjectsWithRequiredExceptionBoundary(){
  List<I18nNativeBuild.Command> plan=I18nNativeBuild.objects(agents,inject,llvm,out);assertEquals(5,plan.size());
  for(I18nNativeBuild.Command command:plan){assertTrue(command.arguments.contains("--target=aarch64-none-elf"));assertFalse(command.arguments.contains("python"));assertFalse(command.arguments.contains("-shared"));}
  assertTrue(plan.get(2).arguments.contains("-fcxx-exceptions"));assertTrue(plan.get(3).arguments.contains("-fcxx-exceptions"));assertTrue(plan.get(0).arguments.contains("-fno-exceptions"));
 }
 @Test void hostPlanExecutesActualScenariosAndNotProductionCatalog(){
  List<I18nNativeBuild.Command> plan=I18nNativeBuild.hostTests(agents,inject,llvm,out);assertEquals(109,plan.size());
  assertTrue(plan.stream().anyMatch(c->c.arguments.contains("stale-origin")));assertTrue(plan.stream().anyMatch(c->c.arguments.contains("mixed-stock-binding")));
  assertTrue(plan.stream().anyMatch(c->c.arguments.contains("builtin-off-on")));assertTrue(plan.stream().anyMatch(c->c.arguments.contains("builtin-detach-denied")));
  assertTrue(plan.stream().noneMatch(c->c.arguments.contains("agents.json")));
 }
 @Test void outputCannotEscapeOwnedBuild(){assertThrows(IllegalArgumentException.class,()->I18nNativeBuild.objects(agents,inject,llvm,agents.resolve("../other")));}
}
