/**
 * This software is provided under the terms of the Minecraft Forge Public
 * License v1.0.
 */

package net.minecraftforge.common;

import java.util.Locale;

public class ForgeVersion
{
    // Haswell-Forge internal version: 24.0.0.0 (release tag/artifact: v24)
    public static final int majorVersion    = 24;
    public static final int minorVersion    = 0;
    public static final int revisionVersion = 0;
    public static final int buildVersion    = 0;

    public static int getMajorVersion()
    {
        return majorVersion;
    }

    public static int getMinorVersion()
    {
        return minorVersion;
    }

    public static int getRevisionVersion()
    {
        return revisionVersion;
    }

    public static int getBuildVersion()
    {
        return buildVersion;
    }

    public static Status getStatus()
    {
        // Haswell-Forge performs no update check (removed in v4), so the
        // version is always reported as up to date.
        return Status.UP_TO_DATE;
    }

    public static String getTarget()
    {
        return null;
    }

    public static String getVersion()
    {
        return String.format(Locale.ENGLISH, "%d.%d.%d.%d", majorVersion, minorVersion, revisionVersion, buildVersion);
    }

    public static enum Status
    {
        PENDING,
        FAILED,
        UP_TO_DATE,
        OUTDATED,
        AHEAD,
        BETA,
        BETA_OUTDATED
    }

    /**
     * @deprecated The Forge update check was removed in Haswell-Forge v4.
     *             This method is a no-op kept only for API compatibility.
     */
    @Deprecated
    public static void startVersionCheck()
    {
        // intentionally empty: no version check is performed
    }
}
