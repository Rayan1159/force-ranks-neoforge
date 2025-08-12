package org.niveus.permissions;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

public final class RankCommands {
    private RankCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("rank")
            .requires(src -> src.hasPermission(3)) // ops and console
            .then(Commands.literal("create")
                .then(Commands.argument("name", StringArgumentType.word())
                    .executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "name");
                        boolean ok = PermissionService.get().createRank(name);
                        PermissionService.get().saveIfDirty();
                        feedback(ctx.getSource(), ok ? "Created rank '" + name + "'" : "Rank already exists: '" + name + "'");
                        return ok ? 1 : 0;
                    })
                )
            )
            .then(Commands.literal("delete")
                .then(Commands.argument("name", StringArgumentType.word())
                    .executes(ctx -> {
                        String name = StringArgumentType.getString(ctx, "name");
                        boolean ok = PermissionService.get().deleteRank(name);
                        PermissionService.get().saveIfDirty();
                        feedback(ctx.getSource(), ok ? "Deleted rank '" + name + "'" : "No such rank: '" + name + "'");
                        return ok ? 1 : 0;
                    })
                )
            )
            .then(Commands.literal("addrankperm")
                .then(Commands.argument("rank", StringArgumentType.word())
                    .then(Commands.argument("permission", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            String rank = StringArgumentType.getString(ctx, "rank");
                            String perm = StringArgumentType.getString(ctx, "permission");
                            boolean ok = PermissionService.get().addPermissionToRank(rank, perm);
                            PermissionService.get().saveIfDirty();
                            feedback(ctx.getSource(), ok ? "Added permission '" + perm + "' to '" + rank + "'" : "Nothing changed");
                            return ok ? 1 : 0;
                        })
                    )
                )
            )
            .then(Commands.literal("removerankperm")
                .then(Commands.argument("rank", StringArgumentType.word())
                    .then(Commands.argument("permission", StringArgumentType.greedyString())
                        .executes(ctx -> {
                            String rank = StringArgumentType.getString(ctx, "rank");
                            String perm = StringArgumentType.getString(ctx, "permission");
                            boolean ok = PermissionService.get().removePermissionFromRank(rank, perm);
                            PermissionService.get().saveIfDirty();
                            feedback(ctx.getSource(), ok ? "Removed permission '" + perm + "' from '" + rank + "'" : "Nothing changed");
                            return ok ? 1 : 0;
                        })
                    )
                )
            )
            .then(Commands.literal("addplayerrank")
                .then(Commands.argument("uuid", StringArgumentType.word())
                    .then(Commands.argument("rank", StringArgumentType.word())
                        .executes(ctx -> {
                            String uuidStr = StringArgumentType.getString(ctx, "uuid");
                            String rank = StringArgumentType.getString(ctx, "rank");
                            try {
                                UUID uuid = UUID.fromString(uuidStr);
                                boolean ok = PermissionService.get().addUserToRank(uuid, rank);
                                PermissionService.get().saveIfDirty();
                                feedback(ctx.getSource(), ok ? "Added player " + uuid + " to '" + rank + "'" : "Failed (rank missing?)");
                                return ok ? 1 : 0;
                            } catch (IllegalArgumentException ex) {
                                feedback(ctx.getSource(), "Invalid UUID: " + uuidStr);
                                return 0;
                            }
                        })
                    )
                )
            )
            .then(Commands.literal("removeplayerrank")
                .then(Commands.argument("uuid", StringArgumentType.word())
                    .then(Commands.argument("rank", StringArgumentType.word())
                        .executes(ctx -> {
                            String uuidStr = StringArgumentType.getString(ctx, "uuid");
                            String rank = StringArgumentType.getString(ctx, "rank");
                            try {
                                UUID uuid = UUID.fromString(uuidStr);
                                boolean ok = PermissionService.get().removeUserFromRank(uuid, rank);
                                PermissionService.get().saveIfDirty();
                                feedback(ctx.getSource(), ok ? "Removed player " + uuid + " from '" + rank + "'" : "Nothing changed");
                                return ok ? 1 : 0;
                            } catch (IllegalArgumentException ex) {
                                feedback(ctx.getSource(), "Invalid UUID: " + uuidStr);
                                return 0;
                            }
                        })
                    )
                )
            )
            .then(Commands.literal("listranks")
                .executes(ctx -> {
                    var ranks = PermissionService.get().getAllRanks();
                    feedback(ctx.getSource(), ranks.isEmpty() ? "No ranks defined" : String.join(", ", ranks));
                    return ranks.isEmpty() ? 0 : 1;
                })
            )
            .then(Commands.literal("save")
                .executes(ctx -> {
                    PermissionService.get().saveNow();
                    feedback(ctx.getSource(), "Permissions saved.");
                    return 1;
                })
            )
            .then(Commands.literal("reload")
                .executes(ctx -> {
                    PermissionService.get().loadFromDiskIfPresent();
                    feedback(ctx.getSource(), "Permissions reloaded.");
                    return 1;
                })
            )
        );
    }

    private static void feedback(CommandSourceStack source, String message) {
        source.sendSuccess(() -> Component.literal("[ForceRanks] " + message), true);
    }
}
