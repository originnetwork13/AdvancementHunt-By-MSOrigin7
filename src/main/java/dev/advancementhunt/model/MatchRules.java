package dev.advancementhunt.model;

/**
 * Runtime-mutable match rules configured from config.yml and toggled in /hunt setup.
 */
public final class MatchRules {

    private HuntMode mode;
    private boolean pvpEnabled;
    private boolean keepInventory;
    private boolean revokeTargetOnStart;
    private int headstartGraceSeconds;
    private boolean trackerCompass;
    private boolean hintsEnabled;
    private boolean syncSpawnOnStart;
    private int spawnSpreadRadius;
    private boolean rematchNewWorld;

    public MatchRules(
            HuntMode mode,
            boolean pvpEnabled,
            boolean keepInventory,
            boolean revokeTargetOnStart,
            int headstartGraceSeconds,
            boolean trackerCompass,
            boolean hintsEnabled,
            boolean syncSpawnOnStart,
            int spawnSpreadRadius,
            boolean rematchNewWorld
    ) {
        this.mode = mode;
        this.pvpEnabled = pvpEnabled;
        this.keepInventory = keepInventory;
        this.revokeTargetOnStart = revokeTargetOnStart;
        this.headstartGraceSeconds = Math.max(0, headstartGraceSeconds);
        this.trackerCompass = trackerCompass;
        this.hintsEnabled = hintsEnabled;
        this.syncSpawnOnStart = syncSpawnOnStart;
        this.spawnSpreadRadius = Math.max(0, spawnSpreadRadius);
        this.rematchNewWorld = rematchNewWorld;
    }

    public HuntMode mode() {
        return mode;
    }

    public void setMode(HuntMode mode) {
        this.mode = mode;
    }

    public boolean pvpEnabled() {
        return pvpEnabled;
    }

    public void togglePvp() {
        this.pvpEnabled = !this.pvpEnabled;
    }

    public boolean keepInventory() {
        return keepInventory;
    }

    public void toggleKeepInventory() {
        this.keepInventory = !this.keepInventory;
    }

    public boolean revokeTargetOnStart() {
        return revokeTargetOnStart;
    }

    public void toggleRevokeTargetOnStart() {
        this.revokeTargetOnStart = !this.revokeTargetOnStart;
    }

    public int headstartGraceSeconds() {
        return headstartGraceSeconds;
    }

    public void cycleHeadstartGraceSeconds() {
        this.headstartGraceSeconds = switch (this.headstartGraceSeconds) {
            case 0 -> 30;
            case 30 -> 60;
            case 60 -> 120;
            default -> 0;
        };
    }

    public boolean trackerCompass() {
        return trackerCompass;
    }

    public void toggleTrackerCompass() {
        this.trackerCompass = !this.trackerCompass;
    }

    public boolean hintsEnabled() {
        return hintsEnabled;
    }

    public void toggleHintsEnabled() {
        this.hintsEnabled = !this.hintsEnabled;
    }

    public boolean syncSpawnOnStart() {
        return syncSpawnOnStart;
    }

    public void toggleSyncSpawnOnStart() {
        this.syncSpawnOnStart = !this.syncSpawnOnStart;
    }

    public int spawnSpreadRadius() {
        return spawnSpreadRadius;
    }

    public boolean rematchNewWorld() {
        return rematchNewWorld;
    }

    public void toggleRematchNewWorld() {
        this.rematchNewWorld = !this.rematchNewWorld;
    }
}
