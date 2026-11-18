package ru.voboost.i18n;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Builds only the i18n extension objects/tests. Generic QNX runtime/link/signing
 * remains owned by the existing native build and is deliberately not copied. */
public final class I18nNativeBuild {
    private I18nNativeBuild() {}
    public static final class Command {
        public final List<String> arguments;
        Command(List<String> arguments) { this.arguments=Collections.unmodifiableList(new ArrayList<>(arguments)); }
    }
    static final String[] HOST_SOURCES={"i18n_loaded_origin","i18n_dictionary_coverage","i18n_resource_origin","i18n_stock_authority","i18n_modern_origin"};
    public static List<Command> objects(Path agents,Path inject,Path llvm,Path output) {
        validateOutput(agents,output);
        List<Command> result=new ArrayList<>();
        for(String source:HOST_SOURCES) {
            List<String> args=new ArrayList<>(Arrays.asList(llvm.resolve("clang++").toString(),"--target=aarch64-none-elf","-std=c++14","-O2","-fPIC","-ffreestanding","-fno-builtin","-fno-stack-protector","-fno-rtti","-fno-threadsafe-statics","-Wall","-Wextra","-Werror"));
            boolean exceptions=source.equals("i18n_resource_origin")||source.equals("i18n_stock_authority")||source.equals("i18n_modern_origin");
            if(source.equals("i18n_modern_origin"))args.add("-Wno-return-type-c-linkage");
            args.add(exceptions?"-fexceptions":"-fno-exceptions");if(exceptions)args.add("-fcxx-exceptions");
            includes(args,agents,inject);
            args.addAll(Arrays.asList("-c",inject.resolve("cluster/service/"+source+".cpp").toString(),"-o",output.resolve(source+".o").toString()));
            result.add(new Command(args));
        }
        return Collections.unmodifiableList(result);
    }
    public static List<Command> hostTests(Path agents,Path inject,Path llvm,Path output) {
        validateOutput(agents,output);List<Command> commands=new ArrayList<>();
        addTest(commands,agents,inject,llvm,output,"coverage",new String[]{"i18n_dictionary_coverage"},"dictionary_coverage",new String[][]{{}});
        addTest(commands,agents,inject,llvm,output,"origin",new String[]{"i18n_loaded_origin","i18n_dictionary_coverage","i18n_resource_origin"},"origin_capture",new String[][]{{}});
        addTest(commands,agents,inject,llvm,output,"modern",new String[]{"i18n_loaded_origin","i18n_resource_origin"},"modern_origin",new String[][]{{}});
        addTest(commands,agents,inject,llvm,output,"authority",new String[]{"i18n_loaded_origin","i18n_dictionary_coverage","i18n_stock_authority"},"stock_authority",new String[][]{{"success"},{"missing-key"},{"bad-format"},{"han"},{"off-ui"},{"missing-source"},{"stale-origin"},{"cycle"},{"missing-method"},{"waiting-identity"},{"provider-unready"}});
        addTest(commands,agents,inject,llvm,output,"reader",new String[]{},"stock_resources",new String[][]{{}});
        addTest(commands,agents,inject,llvm,output,"agent",new String[]{},"native_agent",new String[][]{{"private-provider-late"},{"private-worker-late"},{"private-proof-late"},{"private-init-rejected"},{"private-owner-rejected"},{"private-builtin-race"},{"private-builtin-mismatch"},{"private-applied"},{"private-no-proof"},{"private-incomplete"},{"private-race"},{"private-wait"},{"private-bad-content"},{"private-reload"},{"unknown-config"},{"point"},{"light"},{"normal"},{"stock-only"},{"stock-mismatch"},{"default-stock"},{"mixed-stock-binding"},{"missing-binding"},{"missing-capability"},{"watermark-restart"},{"snapshot-race"}});
        addTest(commands,agents,inject,llvm,output,"object-probe",new String[]{"locale_object_probe"},"locale_object_probe",new String[][]{{"success"},{"missing-method"},{"missing-rtti"},{"wrong-rtti"},{"wrong-descriptor"},{"stale-descriptor"},{"off-ui"},{"identity-unready"},{"upcast-failure"},{"provider-unready"},{"throw-prepare"},{"throw-screen"},{"throw-find"},{"throw-cast"},{"throw-upcast"},{"throw-attached"},{"detached-screen"},{"provider-lost"},{"missing-node-rtti"}});
        addTest(commands,agents,inject,llvm,output,"view-selector",new String[]{},"view_selector",new String[][]{{"success"},{"point"},{"light"},{"unknown"},{"stale"},{"switch-during-acquire"},{"detach"},{"throw"},{"readback"}});
        addTest(commands,agents,inject,llvm,output,"resource-host",new String[]{},"resource_host",new String[][]{{"builtin-off-on"},{"builtin-detach-denied"},{"missing-authority"},{"missing-content"},{"retire-during-probe"},{"cross-thread-stop"},{"stop-compatible"},{"stop-begin"},{"stop-retain"},{"recursive-apply"},{"none"},{"ambiguous"},{"incompatible"},{"retain-denied"},{"unloaded"},{"wrong-content"},{"throw-load"},{"wrong-selection"},{"wrong-locale"},{"stale-during-read"},{"generation-change"},{"success"}});
        addTest(commands,agents,inject,llvm,output,"dictionary-reader",new String[]{},"dictionary_reader",new String[][]{{}});
        addTest(commands,agents,inject,llvm,output,"ui-frame",new String[]{},"ui_frame_state",new String[][]{{}});
        addTest(commands,agents,inject,llvm,output,"exception-forward",new String[]{},"exception_forward",new String[][]{{}});
        Path runtimeBinary=output.resolve("i18n-test-runtime-owner");
        List<String> runtimeCompile=new ArrayList<>(Arrays.asList(llvm.resolve("clang++").toString(),"-std=c++14","-Wall","-Wextra","-Werror","-fsanitize=address,undefined"));
        includes(runtimeCompile,agents,inject);
        runtimeCompile.addAll(Arrays.asList(agents.resolve("src/main/cpp/runtime-cluster/src/product.cpp").toString(),agents.resolve("src/main/cpp/runtime-cluster/tests/i18n_owner_fixture.cpp").toString(),"-o",runtimeBinary.toString()));
        commands.add(new Command(runtimeCompile));
        commands.add(new Command(Arrays.asList(runtimeBinary.toString())));
        commands.add(new Command(Arrays.asList(runtimeBinary.toString(),"retained")));
        return Collections.unmodifiableList(commands);
    }
    private static void includes(List<String> args,Path agents,Path inject) {
        for(Path include:Arrays.asList(inject.resolve("cluster/sdk/include"),inject.resolve("cluster/service"),agents.resolve("src/main/cpp/agents/i18n/ru/src")))args.addAll(Arrays.asList("-I",include.toString()));
    }
    private static void addTest(List<Command> commands,Path agents,Path inject,Path llvm,Path output,String name,String[] sources,String test,String[][] scenarios) {
        Path binary=output.resolve("i18n-test-"+name);
        List<String> args=new ArrayList<>(Arrays.asList(llvm.resolve("clang++").toString(),"-std=c++14","-Wall","-Wextra","-Werror","-fsanitize=address,undefined"));if(name.equals("modern"))args.add("-Wno-return-type-c-linkage");includes(args,agents,inject);
        for(String source:sources)args.add(inject.resolve("cluster/service/"+source+".cpp").toString());
        if(name.equals("reader")||name.equals("agent")||name.equals("view-selector")||name.equals("resource-host")||name.equals("dictionary-reader")||name.equals("exception-forward"))args.add(agents.resolve("src/main/cpp/agents/i18n/ru/src/"+test+".cpp").toString());
        if(name.equals("resource-host"))args.add(agents.resolve("src/main/cpp/agents/i18n/ru/src/view_selector.cpp").toString());
        args.add(agents.resolve("src/main/cpp/agents/i18n/ru/tests/"+test+".cpp").toString());args.addAll(Arrays.asList("-o",binary.toString()));commands.add(new Command(args));
        for(String[] scenario:scenarios){List<String> run=new ArrayList<>();run.add(binary.toString());run.addAll(Arrays.asList(scenario));commands.add(new Command(run));}
    }
    private static void validateOutput(Path agents,Path output) {
        Path root=agents.toAbsolutePath().normalize(),out=output.toAbsolutePath().normalize();
        if(!out.startsWith(root.resolve("build"))||out.equals(root.resolve("build")))throw new IllegalArgumentException("native-output-must-be-inside-agent-build");
    }
    public static void main(String[] args)throws Exception {
        if(args.length!=5)throw new IllegalArgumentException("mode agents inject llvm output required");
        Path agents=Path.of(args[1]).toAbsolutePath().normalize(),inject=Path.of(args[2]).toAbsolutePath().normalize(),llvm=Path.of(args[3]).toAbsolutePath().normalize(),output=Path.of(args[4]).toAbsolutePath().normalize();
        List<Command> commands=args[0].equals("objects")?objects(agents,inject,llvm,output):args[0].equals("host-test")?hostTests(agents,inject,llvm,output):null;
        if(commands==null)throw new IllegalArgumentException("unsupported-native-mode");
        Files.createDirectories(output);Path temporary=agents.getParent().resolve(".work162");Files.createDirectories(temporary);
        StringBuilder report=new StringBuilder();
        try {
            for(Command command:commands) {
                ProcessBuilder builder=new ProcessBuilder(command.arguments);builder.directory(agents.toFile());builder.environment().put("TMPDIR",temporary.toString());builder.redirectErrorStream(true);
                Process process=builder.start();String text=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8);int status=process.waitFor();
                report.append("exit=").append(status).append(' ').append(String.join(" ",command.arguments)).append('\n').append(text);
                if(status!=0)throw new IOException("native-command-failed: "+command.arguments.get(0)+"\n"+text);
            }
        } finally {
            Files.writeString(output.resolve("native-checks.log"),report.toString(),StandardCharsets.UTF_8);
            if(args[0].equals("host-test"))for(String name:Arrays.asList("coverage","origin","modern","authority","reader","agent","object-probe","view-selector","resource-host","dictionary-reader","ui-frame","runtime-owner","exception-forward"))Files.deleteIfExists(output.resolve("i18n-test-"+name));
        }
        System.out.println("PASS "+args[0]+" commands="+commands.size());
    }
}
