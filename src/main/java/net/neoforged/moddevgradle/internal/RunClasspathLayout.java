package net.neoforged.moddevgradle.internal;

/** Selects how a development run separates launch dependencies from discoverable mod outputs. */
public enum RunClasspathLayout {
    MOD_FOLDERS(false),
    ISOLATED_MOD_PATH(true);

    private final boolean excludesModOutputs;

    RunClasspathLayout(boolean excludesModOutputs) {
        this.excludesModOutputs = excludesModOutputs;
    }

    boolean excludesModOutputs() {
        return excludesModOutputs;
    }
}
