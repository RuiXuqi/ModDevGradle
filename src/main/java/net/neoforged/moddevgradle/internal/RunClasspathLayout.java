package net.neoforged.moddevgradle.internal;

/** Selects how a development run separates launch dependencies from discoverable mod outputs. */
public enum RunClasspathLayout {
    STANDARD("fml.modFolders", false),
    CLEANROOM_EXTRA_PATH("crl.dev.extrapath", true);

    private final String discoveryProperty;
    private final boolean excludesModOutputs;

    RunClasspathLayout(String discoveryProperty, boolean excludesModOutputs) {
        this.discoveryProperty = discoveryProperty;
        this.excludesModOutputs = excludesModOutputs;
    }

    String discoveryProperty() {
        return discoveryProperty;
    }

    boolean excludesModOutputs() {
        return excludesModOutputs;
    }
}
