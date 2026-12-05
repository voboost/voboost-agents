package ru.voboost.qnx;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.json.JSONObject;

public final class QnxMinimalistModuleBuild {
    private static final String ARTIFACT = "libagent-cluster-theme-minimalist.so";
    /** Agent3 entry plus the synchronous scene-root entry the implant interposer calls. */
    static final Set<String> EXPORTS = Set.of("vbc_native_agent_v3", "vbc_native_agent_scene_root_v1");
    private static final List<String> SOURCES = List.of(
            "agent", "compact_prefabs", "kanzi_point_scene", "kanzi_visibility",
            "layout_transaction", "point_scene", "private_kzb", "visibility_source");

    private QnxMinimalistModuleBuild() {}

    public static Path build(QnxNativeModuleBuild.Options options) throws Exception {
        Path out = options.output();
        Path owned = options.agents().resolve("build");
        QnxNativeModuleBuild.need(out.startsWith(owned) && !out.equals(owned),
                "Minimalist output outside build directory");
        for (Path parent = out; parent != null && parent.startsWith(owned); parent = parent.getParent()) {
            QnxNativeModuleBuild.need(!Files.isSymbolicLink(parent), "Minimalist output is a symlink");
        }
        Files.createDirectories(out);
        QnxRuntimeBuild.validateSdk(options.agents(), options.sdk(), options.inject().resolve("cluster/sdk"));
        Path llvm = QnxProductBuild.llvm(options.ndk());
        Path source = options.agents().resolve("src/main/cpp/agents/cluster/theme/minimalist/src");
        Path exceptions = options.agents().resolve("src/main/cpp/agents/i18n/ru/src");
        var metadata = QnxLinkInterfaces.load(options.inject().resolve("cluster/tools/qnx-link-interface.json"));
        var runner = new QnxProductBuild.Runner(options.agents());
        try (var work = new QnxProductBuild.OwnedWork(out)) {
            QnxLinkInterfaces.generate(llvm, work.path, metadata, runner);
            Path layout = work.path.resolve("agent.ld");
            Files.writeString(layout, QnxProductBuild.ehLayout(
                    Files.readString(options.inject().resolve("cluster/service/implant.ld"))));
            Path exports = work.path.resolve("agent.map");
            Files.writeString(exports, "{ global: vbc_native_agent_v3; vbc_native_agent_scene_root_v1; local: *; };\n");
            var objects = new ArrayList<String>();
            var cpp = new ArrayList<Path>();
            for (String name : SOURCES) {
                cpp.add(source.resolve(name + ".cpp"));
            }
            cpp.add(exceptions.resolve("exception_forward.cpp"));
            for (Path input : cpp) {
                Path object = work.path.resolve(input.getFileName() + ".o");
                runner.run(List.of(llvm.resolve("clang++").toString(), "--target=aarch64-none-elf",
                        "-DVOBOOST_QNX_BARE_LINK", "-std=c++17", "-O2", "-fPIC", "-ffreestanding",
                        "-fno-builtin", "-fno-stack-protector", "-fexceptions", "-fcxx-exceptions",
                        "-fno-rtti", "-fno-threadsafe-statics", "-Wall", "-Wextra", "-Werror",
                        "-I", options.sdk().resolve("include").toString(), "-c", input.toString(),
                        "-o", object.toString()), Map.of());
                objects.add(object.toString());
            }
            Path unwind = work.path.resolve("exception_forward_asm.o");
            runner.run(List.of(llvm.resolve("clang").toString(), "--target=aarch64-none-elf", "-fPIC",
                    "-c", exceptions.resolve("exception_forward_aarch64.S").toString(),
                    "-o", unwind.toString()), Map.of());
            objects.add(unwind.toString());
            Path candidate = work.path.resolve(ARTIFACT);
            var link = new ArrayList<>(List.of(llvm.resolve("ld.lld").toString(), "-m", "aarch64elf",
                    "--hash-style=gnu", "-z", "now", "--no-rosegment", "--gc-sections", "--no-undefined",
                    "--strip-all", "--eh-frame-hdr", "-T", layout.toString(), "-shared", "-Bsymbolic",
                    "-soname", ARTIFACT, "--version-script", exports.toString()));
            link.addAll(objects);
            link.addAll(List.of(work.path.resolve("gnu-interface.so").toString(),
                    work.path.resolve("libc-interface.so").toString(), "-o", candidate.toString()));
            runner.run(link, Map.of());
            QnxLayoutValidator.validate(Files.readAllBytes(candidate), true, QnxLayoutValidator.Profile.AgentModule);
            var inspection = QnxLinkInterfaces.inspect(llvm, candidate, runner, null);
            QnxNativeModuleBuild.need(ARTIFACT.equals(inspection.soname()) && !inspection.copyRelocations(),
                    "Minimalist SONAME or relocation mismatch");
            QnxNativeModuleBuild.validateImports(inspection, metadata);
            validateExports(inspection);
            return Files.move(candidate, out.resolve(ARTIFACT),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static void validateExports(QnxLinkInterfaces.Inspection actual) {
        Set<String> defined=new TreeSet<>();
        for(String name:actual.symbols().keySet())if(actual.symbols().getJSONObject(name).getBoolean("defined"))defined.add(name);
        QnxNativeModuleBuild.need(defined.equals(EXPORTS),"Minimalist module must export only the Agent3 and scene-root entries");
        for(String name:EXPORTS){JSONObject entry=actual.symbols().getJSONObject(name);
            QnxNativeModuleBuild.need("FUNC".equals(entry.getString("type"))&&"GLOBAL".equals(entry.getString("binding"))&&"DEFAULT".equals(entry.getString("visibility")),"Minimalist export type/binding: "+name);}
    }

    public static void main(String[] args) throws Exception {
        System.out.println(build(QnxNativeModuleBuild.options(args)));
    }
}
