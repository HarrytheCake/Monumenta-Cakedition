package io.github.harrythecake.cakechat;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import java.util.Collection;
import java.util.List;
import net.minecraft.network.chat.Component;

/**
 * A tab in a command: one word of any characters up to the next space (so {@code 中文} or {@code Trade!} need no
 * quotes), or a "quoted name" with spaces in it. Brigadier's own string argument allows only ASCII letters, digits and
 * {@code _-.+} without quotes. Client commands only: never sent to or synced with a server.
 */
final class NameArgument implements ArgumentType<String> {
	private static final SimpleCommandExceptionType EMPTY = new SimpleCommandExceptionType(Component.literal("Expected a tab number or name"));

	static NameArgument name() {
		return new NameArgument();
	}

	@Override
	public String parse(StringReader reader) throws CommandSyntaxException {
		if (reader.canRead() && reader.peek() == '"') {
			return reader.readQuotedString();
		}
		int start = reader.getCursor();
		while (reader.canRead() && reader.peek() != ' ') {
			reader.skip();
		}
		if (reader.getCursor() == start) {
			throw EMPTY.createWithContext(reader);
		}
		return reader.getString().substring(start, reader.getCursor());
	}

	@Override
	public Collection<String> getExamples() {
		return List.of("1", "Trade", "\"My tab\"");
	}
}
