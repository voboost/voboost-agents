package ru.voboost.i18n;
import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
class I18nNativeLogTest {
    private Path fixture()throws Exception {Path root=Path.of(System.getProperty("i18n.projectDirectory")).resolve("build/native-log-tests");Files.createDirectories(root);return Files.createTempDirectory(root,"owned-");}
    @Test void existingLogSymlinkIsReplacedWithoutTouchingItsTarget()throws Exception {
        Path root=fixture();try {
            Path out=root.resolve("out");Files.createDirectory(out);Path outside=root.resolve("preserve.txt");Files.writeString(outside,"preserve");Path log=out.resolve("pw-native-module-build.log");Files.createSymbolicLink(log,outside);
            Path object=out.resolve("module.o");Files.writeString(object,"partial");
            I18nNativeModuleBuild.finishBuild(out,true,"current build",List.of(object));
            assertEquals("preserve",Files.readString(outside));assertFalse(Files.isSymbolicLink(log));assertEquals("current build",Files.readString(log));assertFalse(Files.exists(object));
        }finally{I18nBuild.deleteOwnedTree(root);}
    }
    @Test void logPublicationFailureStillDeletesEveryObjectAndOwnedTemporaryLog()throws Exception {
        Path root=fixture();try {
            Path log=root.resolve("pw-native-module-build.log");Files.createDirectory(log);Files.writeString(log.resolve("preserve"),"foreign directory");
            Path first=root.resolve("first.o"),second=root.resolve("second.o");Files.writeString(first,"partial");Files.writeString(second,"partial");
            assertThrows(java.io.IOException.class,()->I18nNativeModuleBuild.finishBuild(root,true,"build",List.of(first,second)));
            assertFalse(Files.exists(first));assertFalse(Files.exists(second));assertEquals("foreign directory",Files.readString(log.resolve("preserve")));
            try(var files=Files.list(root)){assertEquals(List.of(log),files.toList());}
        }finally{I18nBuild.deleteOwnedTree(root);}
    }
}
