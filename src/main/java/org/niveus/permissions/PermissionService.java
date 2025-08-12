package org.niveus.permissions;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Simple string-based permission and rank manager for ForceRanks.
 *
 * Data format example:
 * {
 *   "ranks": { "admin": ["*"], "mod": ["forceranks.rank.*"] },
 *   "users": { "<uuid>": ["admin"] }
 * }
 */
public final class PermissionService {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type DATA_TYPE = new TypeToken<PermissionsData>() {}.getType();

    private static final PermissionService INSTANCE = new PermissionService();

    private final Map<String, Set<String>> rankToPermissions;
    private final Map<UUID, Set<String>> userToRanks;
    private boolean dirty;

    private PermissionService() {
        this.rankToPermissions = new HashMap<>();
        this.userToRanks = new HashMap<>();
        this.dirty = false;
    }

    public static PermissionService get() {
        return INSTANCE;
    }

    // -------------------- Public API --------------------

    public synchronized boolean createRank(String rankName) {
        String key = normalizeRank(rankName);
        if (key.isEmpty()) return false;
        if (rankToPermissions.containsKey(key)) return false;
        rankToPermissions.put(key, new HashSet<>());
        dirty = true;
        return true;
    }

    public synchronized boolean deleteRank(String rankName) {
        String key = normalizeRank(rankName);
        if (!rankToPermissions.containsKey(key)) return false;
        rankToPermissions.remove(key);
        for (Set<String> ranks : userToRanks.values()) {
            ranks.remove(key);
        }
        dirty = true;
        return true;
    }

    public synchronized boolean addPermissionToRank(String rankName, String permission) {
        String key = normalizeRank(rankName);
        if (key.isEmpty()) return false;
        Set<String> perms = rankToPermissions.computeIfAbsent(key, k -> new HashSet<>());
        boolean changed = perms.add(normalizePermission(permission));
        if (changed) dirty = true;
        return changed;
    }

    public synchronized boolean removePermissionFromRank(String rankName, String permission) {
        String key = normalizeRank(rankName);
        Set<String> perms = rankToPermissions.get(key);
        if (perms == null) return false;
        boolean changed = perms.remove(normalizePermission(permission));
        if (changed) dirty = true;
        return changed;
    }

    public synchronized boolean addUserToRank(UUID userId, String rankName) {
        String key = normalizeRank(rankName);
        if (!rankToPermissions.containsKey(key)) return false;
        boolean changed = userToRanks.computeIfAbsent(userId, k -> new HashSet<>()).add(key);
        if (changed) dirty = true;
        return changed;
    }

    public synchronized boolean removeUserFromRank(UUID userId, String rankName) {
        String key = normalizeRank(rankName);
        Set<String> ranks = userToRanks.get(userId);
        if (ranks == null) return false;
        boolean changed = ranks.remove(key);
        if (changed) dirty = true;
        if (ranks.isEmpty()) userToRanks.remove(userId);
        return changed;
    }

    public synchronized boolean hasPermission(UUID userId, String permission) {
        String normalizedPermission = normalizePermission(permission);
        Set<String> ranks = userToRanks.get(userId);
        if (ranks == null || ranks.isEmpty()) return false;
        for (String rank : ranks) {
            Set<String> perms = rankToPermissions.get(rank);
            if (perms == null) continue;
            if (permitted(perms, normalizedPermission)) return true;
        }
        return false;
    }

    public synchronized Set<String> getAllRanks() {
        return Collections.unmodifiableSet(rankToPermissions.keySet());
    }

    public synchronized Set<String> getRankPermissions(String rankName) {
        return Collections.unmodifiableSet(rankToPermissions.getOrDefault(normalizeRank(rankName), Collections.emptySet()));
    }

    public synchronized Set<String> getUserRanks(UUID userId) {
        return Collections.unmodifiableSet(userToRanks.getOrDefault(userId, Collections.emptySet()));
    }

    // -------------------- Persistence --------------------

    public synchronized void loadFromDiskIfPresent() {
        Path file = getDataFile();
        if (!Files.exists(file)) return;
        try (Reader reader = Files.newBufferedReader(file)) {
            PermissionsData data = new Gson().fromJson(reader, DATA_TYPE);
            if (data != null) {
                rankToPermissions.clear();
                userToRanks.clear();
                if (data.ranks != null) {
                    for (Map.Entry<String, Set<String>> e : data.ranks.entrySet()) {
                        String rank = normalizeRank(e.getKey());
                        Set<String> perms = new HashSet<>();
                        if (e.getValue() != null) {
                            for (String p : e.getValue()) perms.add(normalizePermission(p));
                        }
                        rankToPermissions.put(rank, perms);
                    }
                }
                if (data.users != null) {
                    for (Map.Entry<String, Set<String>> e : data.users.entrySet()) {
                        try {
                            UUID id = UUID.fromString(e.getKey());
                            Set<String> ranks = new HashSet<>();
                            if (e.getValue() != null) {
                                for (String r : e.getValue()) ranks.add(normalizeRank(r));
                            }
                            if (!ranks.isEmpty()) userToRanks.put(id, ranks);
                        } catch (IllegalArgumentException ignored) { }
                    }
                }
                dirty = false;
            }
        } catch (IOException ex) {
            // ignore malformed file
        }
    }

    public synchronized void saveIfDirty() {
        if (!dirty) return;
        saveNow();
    }

    public synchronized void saveNow() {
        PermissionsData data = new PermissionsData();
        data.ranks = new HashMap<>();
        for (Map.Entry<String, Set<String>> e : rankToPermissions.entrySet()) {
            data.ranks.put(e.getKey(), new HashSet<>(e.getValue()));
        }
        data.users = new HashMap<>();
        for (Map.Entry<UUID, Set<String>> e : userToRanks.entrySet()) {
            data.users.put(e.getKey().toString(), new HashSet<>(e.getValue()));
        }

        Path file = getDataFile();
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file)) {
                GSON.toJson(data, writer);
            }
            dirty = false;
        } catch (IOException ignored) { }
    }

    private static Path getDataFile() {
        // Store under config/forceranks/permissions.json
        return Paths.get("config", "forceranks", "permissions.json");
    }

    // -------------------- Helpers --------------------

    private static boolean permitted(Set<String> grantedPermissions, String query) {
        for (String granted : grantedPermissions) {
            if (Objects.equals(granted, "*")) return true;
            if (granted.endsWith("*")) {
                String prefix = granted.substring(0, granted.length() - 1);
                if (query.startsWith(prefix)) return true;
            } else if (granted.equals(query)) {
                return true;
            }
        }
        return false;
    }

    private static String normalizeRank(String rank) {
        return rank == null ? "" : rank.trim().toLowerCase();
    }

    private static String normalizePermission(String permission) {
        return permission == null ? "" : permission.trim().toLowerCase();
    }

    private static class PermissionsData {
        Map<String, Set<String>> ranks;
        Map<String, Set<String>> users;
    }
}
