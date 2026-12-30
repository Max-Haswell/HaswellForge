/**
 * This software is provided under the terms of the Minecraft Forge Public
 * License v1.0.
 */

package net.minecraftforge.common;
import static net.minecraftforge.common.ForgeVersion.Status.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.util.Locale;
import java.util.Map;

import com.google.gson.Gson;

import cpw.mods.fml.common.versioning.ArtifactVersion;
import cpw.mods.fml.common.versioning.DefaultArtifactVersion;

public class ForgeVersion
{
    // Haswell-Forge internal version: 3.0.0.0 (release tag/artifact: v3)
    public static final int majorVersion    = 3;
    public static final int minorVersion    = 0;
    public static final int revisionVersion = 0;
    public static final int buildVersion    = 0;

    private static final String VERSION_CHECK_URL = "https://files.minecraftforge.net/maven/net/minecraftforge/forge/promotions_slim.json";
    private static final int CONNECT_TIMEOUT_MS = 10000;
    private static final int READ_TIMEOUT_MS = 10000;
    private static final int MAX_RESPONSE_BYTES = 1024 * 1024;

    private static volatile Status status = PENDING;
    private static volatile String target = null;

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
        return status;
    }

    public static String getTarget()
    {
        return target;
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

    public static void startVersionCheck()
    {
        Thread check = new Thread("Forge Version Check")
        {
            @Override
            public void run()
            {
                try
                {
                    URL url = new URL(VERSION_CHECK_URL);
                    URLConnection connection = url.openConnection();
                    connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
                    connection.setReadTimeout(READ_TIMEOUT_MS);

                    int declaredLength = connection.getContentLength();
                    if (declaredLength > MAX_RESPONSE_BYTES)
                    {
                        throw new IOException("Version check response too large");
                    }

                    String data = readResponse(connection.getInputStream());

                    Map<?, ?> json = new Gson().fromJson(data, Map.class);
                    if (json == null)
                    {
                        throw new IOException("Empty version check response");
                    }
                    Object promosObj = json.get("promos");
                    if (!(promosObj instanceof Map))
                    {
                        throw new IOException("Invalid version check response");
                    }
                    Map<?, ?> promos = (Map<?, ?>) promosObj;

                    String rec = getPromoVersion(promos, MinecraftForge.MC_VERSION + "-recommended");
                    String lat = getPromoVersion(promos, MinecraftForge.MC_VERSION + "-latest");
                    ArtifactVersion current = new DefaultArtifactVersion(getVersion());

                    if (rec != null)
                    {
                        ArtifactVersion recommended = new DefaultArtifactVersion(rec);
                        int diff = recommended.compareTo(current);

                        if (diff == 0)
                            status = UP_TO_DATE;
                        else if (diff < 0)
                        {
                            status = AHEAD;
                            if (lat != null)
                            {
                                if (current.compareTo(new DefaultArtifactVersion(lat)) < 0)
                                {
                                    status = OUTDATED;
                                    target = lat;
                                }
                            }
                        }
                        else
                        {
                            status = OUTDATED;
                            target = rec;
                        }
                    }
                    else if (lat != null)
                    {
                        if (current.compareTo(new DefaultArtifactVersion(lat)) < 0)
                        {
                            status = BETA_OUTDATED;
                            target = lat;
                        }
                        else
                            status = BETA;
                    }
                    else
                        status = BETA;
                }
                catch (Exception e)
                {
                    e.printStackTrace();
                    status = FAILED;
                }
            }
        };
        check.setDaemon(true);
        check.start();
    }

    private static String readResponse(InputStream in) throws IOException
    {
        try
        {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int count;
            int total = 0;
            while ((count = in.read(chunk)) != -1)
            {
                total += count;
                if (total > MAX_RESPONSE_BYTES)
                {
                    throw new IOException("Version check response too large");
                }
                buffer.write(chunk, 0, count);
            }
            return new String(buffer.toByteArray(), "UTF-8");
        }
        finally
        {
            in.close();
        }
    }

    private static String getPromoVersion(Map<?, ?> promos, String key)
    {
        Object value = promos.get(key);
        return value instanceof String ? (String) value : null;
    }
}
