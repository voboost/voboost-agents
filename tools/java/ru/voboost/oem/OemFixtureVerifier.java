package ru.voboost.oem;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import javax.tools.*;
import javax.xml.parsers.DocumentBuilderFactory;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;

import org.json.JSONArray;
import org.json.JSONObject;

/** Build-only structural checks for the retained OEM test slices and their declared adaptations. */
public final class OemFixtureVerifier {
    private static final List<String> PROFILES =
            List.of("free09-cn-603", "free11-cn-720", "free11-ru-rc71", "free11-ru-rc1");
    private static final Set<String> TRANSFORMATIONS =
            Set.of(
                    "strip-unsupported-imports",
                    "stub-fragment-instantiation",
                    "keep-menu-radio-buttons-creation-and-listener-firing");
    private static final Map<String, String> REQUIRED_MEMBERS =
            Map.of(
                    "MAIN_NAV_IDS", "field MAIN_NAV_IDS:String[]",
                    "MAIN_BTNS", "field MAIN_BTNS:List<RadioButton>",
                    "radioGroup", "field radioGroup:QGRadioGroup",
                    "performMenuOpen", "method performMenuOpen:void(int)",
                    "changeOrCreateFragment", "method changeOrCreateFragment:void(String)",
                    "createFragmentByTag", "method createFragmentByTag:Fragment(String)",
                    "updateTheme", "method updateTheme:void()",
                    "onWindowFocusChanged", "method onWindowFocusChanged:void(boolean)");
    private static final Map<String, String> OUTPUTS =
            Map.of(
                    "outputPath", "java/com/qinggan/app/setting/activity/MainActivity.java",
                    "resourceOutputPath", "res/layout/activity_root.xml",
                    "menuLayoutOutputPath", "res/layout/layout_menu_with_icon.xml",
                    "adapterOutputPath",
                            "java/com/qinggan/app/setting/activity/OemHookAdapter.java");

    private OemFixtureVerifier() {}

    /** Overrides contain only changed fixture bytes; the committed sources stay in place. */
    public static List<String> verify(Path project, Map<String, byte[]> overrides)
            throws Exception {
        List<String> failures = new ArrayList<>();
        for (String profile : PROFILES) {
            String manifestPath = "stubs/fixtures/" + profile + "/setting-manifest.json";
            JSONObject manifest =
                    new JSONObject(
                            new String(
                                    read(project, overrides, manifestPath),
                                    StandardCharsets.UTF_8));
            if (manifest.getInt("schema") != 1 || !profile.equals(manifest.getString("profile")))
                failures.add("MANIFEST " + profile);
            JSONArray imports = manifest.getJSONArray("imports");
            if (imports.length() != 1) {
                failures.add("IMPORTS " + profile + ": expected one retained slice");
                continue;
            }
            for (Object item : imports) {
                JSONObject imported = (JSONObject) item;
                JSONArray selected = imported.getJSONArray("selectedMembers");
                Set<Object> declared = new HashSet<>();
                for (Object member : selected) declared.add(member);
                if (selected.length() != REQUIRED_MEMBERS.size()
                        || !declared.equals(REQUIRED_MEMBERS.keySet())) {
                    failures.add("MEMBERS " + profile + ": retained slice contract differs");
                }
                for (Object transformation : imported.getJSONArray("transformations")) {
                    if (!TRANSFORMATIONS.contains(transformation))
                        failures.add("UNDECLARED " + profile + ": " + transformation);
                }
                for (Map.Entry<String, String> output : OUTPUTS.entrySet()) {
                    String relative = "stubs/settings-oem/src/" + profile + "/" + output.getValue();
                    if (!relative.equals(imported.getString(output.getKey()))) {
                        failures.add(
                                "OUTPUT " + profile + ": invalid role path for " + output.getKey());
                    }
                    byte[] bytes = read(project, overrides, relative);
                    if (relative.endsWith(".java")) {
                        Set<String> members = javaMembers(relative, bytes, failures);
                        if (output.getKey().equals("outputPath")) {
                            for (Map.Entry<String, String> required : REQUIRED_MEMBERS.entrySet()) {
                                if (!members.contains(required.getValue()))
                                    failures.add("MEMBER " + profile + ": " + required.getKey());
                            }
                        }
                    } else if (relative.endsWith(".xml")) {
                        try {
                            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                            factory.setFeature(
                                    "http://apache.org/xml/features/disallow-doctype-decl", true);
                            factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
                        } catch (Exception invalid) {
                            failures.add(
                                    "XML " + relative + ": " + invalid.getClass().getSimpleName());
                        }
                    } else {
                        failures.add("OUTPUT " + relative);
                    }
                }
            }
        }
        return failures;
    }

    private static byte[] read(Path project, Map<String, byte[]> overrides, String relative)
            throws Exception {
        byte[] replacement = overrides.get(relative);
        return replacement == null ? Files.readAllBytes(project.resolve(relative)) : replacement;
    }

    private static Set<String> javaMembers(String path, byte[] bytes, List<String> failures)
            throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null)
            throw new IllegalStateException("JDK compiler required for OEM fixture checks");
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        JavaFileObject source =
                new SimpleJavaFileObject(
                        URI.create("string:///" + Path.of(path).getFileName()),
                        JavaFileObject.Kind.SOURCE) {
                    @Override
                    public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                        return new String(bytes, StandardCharsets.UTF_8);
                    }
                };
        Set<String> members = new HashSet<>();
        try (StandardJavaFileManager files =
                compiler.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8)) {
            JavacTask task =
                    (JavacTask)
                            compiler.getTask(
                                    null,
                                    files,
                                    diagnostics,
                                    List.of("-proc:none"),
                                    null,
                                    List.of(source));
            for (CompilationUnitTree unit : task.parse()) {
                if (unit.getPackageName() == null
                        || !unit.getPackageName()
                                .toString()
                                .equals("com.qinggan.app.setting.activity")) continue;
                for (Tree declaration : unit.getTypeDecls()) {
                    if (declaration.getKind() != Tree.Kind.CLASS) continue;
                    ClassTree owner = (ClassTree) declaration;
                    if (!owner.getSimpleName().contentEquals("MainActivity")) continue;
                    for (Tree member : owner.getMembers()) {
                        if (member instanceof VariableTree) {
                            VariableTree field = (VariableTree) member;
                            members.add("field " + field.getName() + ":" + field.getType());
                        } else if (member instanceof MethodTree) {
                            MethodTree method = (MethodTree) member;
                            if (method.getBody() == null || method.getReturnType() == null)
                                continue;
                            StringJoiner parameters = new StringJoiner(",");
                            for (VariableTree parameter : method.getParameters())
                                parameters.add(parameter.getType().toString());
                            members.add(
                                    "method "
                                            + method.getName()
                                            + ":"
                                            + method.getReturnType()
                                            + "("
                                            + parameters
                                            + ")");
                        }
                    }
                }
            }
        }
        for (Diagnostic<?> diagnostic : diagnostics.getDiagnostics()) {
            if (diagnostic.getKind() == Diagnostic.Kind.ERROR)
                failures.add("JAVA " + path + ": " + diagnostic.getCode());
        }
        return members;
    }
}
