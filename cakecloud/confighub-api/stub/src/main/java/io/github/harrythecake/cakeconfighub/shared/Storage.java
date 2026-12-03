package io.github.harrythecake.cakeconfighub.shared;

import java.util.List;
import java.util.function.Consumer;

/** COMPILE-ONLY STUB (see {@code CakeConfighubApi}'s stub). */
public interface Storage {
	String describe();

	List<String> list() throws ProfileException;

	Profile read(String name) throws ProfileException;

	Profile update(String name, Consumer<Profile> change) throws ProfileException;

	void create(Profile profile) throws ProfileException;

	void rename(String from, String to) throws ProfileException;

	void delete(String name) throws ProfileException;

	String deviceId() throws ProfileException;
}
