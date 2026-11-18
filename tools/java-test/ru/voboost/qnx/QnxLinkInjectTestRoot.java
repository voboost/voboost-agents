package ru.voboost.qnx;

import java.nio.file.*;

/** Shared inject-project resolution for the QNX tool tests: system property, then workspace sibling. */
final class QnxLinkInjectTestRoot {
    private QnxLinkInjectTestRoot(){}
    static Path root(){
        String explicit=System.getProperty("voboost.inject.dir");
        Path base=explicit!=null?Path.of(explicit):Path.of("..","voboost-inject");
        Path root=base.toAbsolutePath().normalize();
        if(!Files.isRegularFile(root.resolve("cluster/tools/qnx-link-interface.json")))throw new AssertionError("inject project not found at "+root);
        return root;
    }
}
