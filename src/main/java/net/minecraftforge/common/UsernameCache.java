package net.minecraftforge.common;

import static com.google.common.base.Preconditions.checkNotNull;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.Charset;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.google.common.base.Charsets;
import com.google.common.collect.ImmutableMap;
import com.google.common.io.Files;
import com.google.common.reflect.TypeToken;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;

import cpw.mods.fml.relauncher.FMLInjectionData;

/**
 * Caches player's last known usernames
 * <p>
 * Modders should use {@link #getLastKnownUsername(UUID)} to determine a players
 * last known username.<br>
 * For convenience, {@link #getMap()} is provided to get an immutable copy of
 * the caches underlying map.
 */
public final class UsernameCache {

    // Written during login handling and read through the public API from arbitrary mod
    // threads; the save thread also serializes the map concurrently. A plain HashMap can
    // lose entries or fail under such access, so the cache must be thread-safe.
    private static final Map<UUID, String> map = new ConcurrentHashMap<UUID, String>();
    private static final Object saveLock = new Object();
    private static boolean saveScheduled;
    private static boolean saveRequested;

    private static final Charset charset = Charsets.UTF_8;

    private static final File saveFile = new File( /* The minecraft dir */(File) FMLInjectionData.data()[6], "usernamecache.json");
    private static final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    private static final Logger log = LogManager.getLogger(UsernameCache.class);

    private UsernameCache() {}

    /**
     * Set a player's current username
     * 
     * @param uuid
     *            the player's {@link java.util.UUID UUID}
     * @param username
     *            the player's username
     */
    protected static void setUsername(UUID uuid, String username)
    {
        checkNotNull(uuid);
        checkNotNull(username);

        if (username.equals(map.get(uuid))) return;

        map.put(uuid, username);
        save();
    }

    /**
     * Remove a player's username from the cache
     * 
     * @param uuid
     *            the player's {@link java.util.UUID UUID}
     * @return if the cache contained the user
     */
    protected static boolean removeUsername(UUID uuid)
    {
        checkNotNull(uuid);

        if (map.remove(uuid) != null)
        {
            save();
            return true;
        }
        
        return false;
    }

    /**
     * Get the player's last known username
     * <p>
     * <b>May be <code>null</code></b>
     * 
     * @param uuid
     *            the player's {@link java.util.UUID UUID}
     * @return the player's last known username, or <code>null</code> if the
     *         cache doesn't have a record of the last username
     */
    @Nullable
    public static String getLastKnownUsername(UUID uuid)
    {
        checkNotNull(uuid);
        return map.get(uuid);
    }

    /**
     * Check if the cache contains the given player's username
     * 
     * @param uuid
     *            the player's {@link java.util.UUID UUID}
     * @return if the cache contains a username for the given player
     */
    public static boolean containsUUID(UUID uuid)
    {
        checkNotNull(uuid);
        return map.containsKey(uuid);
    }

    /**
     * Get an immutable copy of the cache's underlying map
     * 
     * @return the map
     */
    public static Map<UUID, String> getMap()
    {
        return ImmutableMap.copyOf(map);
    }

    /**
     * Save the cache to file
     */
    protected static void save()
    {
        synchronized (saveLock)
        {
            if (saveScheduled)
            {
                // A save thread is already running; ask it to write once more with the
                // latest contents instead of queueing another thread per change.
                saveRequested = true;
                return;
            }
            saveScheduled = true;
            saveRequested = false;
        }
        new SaveThread().start();
    }

    /**
     * Load the cache from file
     */
    protected static void load()
    {
        if (!saveFile.exists()) return;

        try
        {

            String json = Files.toString(saveFile, charset);
            Type type = new TypeToken<Map<UUID, String>>() {}.getType();

            Map<UUID, String> loaded = gson.fromJson(json, type);
            if (loaded != null)
            {
                map.clear();
                for (Map.Entry<UUID, String> entry : loaded.entrySet())
                {
                    if (entry.getKey() != null && entry.getValue() != null)
                    {
                        map.put(entry.getKey(), entry.getValue());
                    }
                    else
                    {
                        log.warn("Skipping invalid username cache entry: {}", entry.getKey());
                    }
                }
            }
        }
        catch (JsonSyntaxException e)
        {
            log.error("Could not parse username cache file as valid json, deleting file", e);
            saveFile.delete();
        }
        catch (IOException e)
        {
            log.error("Failed to read username cache file from disk, deleting file", e);
            saveFile.delete();
        }
    }

    /**
     * Used for saving the {@link com.google.gson.Gson#toJson(Object) Gson}
     * representation of the cache to disk
     */
    private static class SaveThread extends Thread {

        @Override
        public void run()
        {
            while (true)
            {
                synchronized (saveLock)
                {
                    saveRequested = false;
                }
                try
                {
                    String data = gson.toJson(map);
                    // Make sure we don't save when another thread is still saving
                    synchronized (saveFile)
                    {
                        Files.write(data, saveFile, charset);
                    }
                }
                catch (Exception e)
                {
                    log.error("Failed to save username cache to file!", e);
                }
                synchronized (saveLock)
                {
                    if (!saveRequested)
                    {
                        saveScheduled = false;
                        return;
                    }
                }
            }
        }
    }
}