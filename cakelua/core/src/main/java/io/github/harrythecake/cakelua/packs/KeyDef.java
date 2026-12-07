package io.github.harrythecake.cakelua.packs;

import org.jetbrains.annotations.Nullable;

/**
 * A key a script pack declares in its manifest ({@code keys: [{ id: "open", name: "Open the map", default: "g" }]},
 * permission {@code keys}). M2 question 3: keys appear in vanilla's Controls screen (category = the pack's name) and are
 * registered when the game starts; a pack added while the game runs gets its keys after a restart. The pack's lang file
 * may name it ({@code key.<id>}).
 *
 * @param defaultKey A key name as Minecraft writes it after {@code key.keyboard.} ({@code g}, {@code f6},
 *                   {@code left.shift}), or null for unbound.
 */
public record KeyDef(String id, String name, @Nullable String defaultKey) {
}
