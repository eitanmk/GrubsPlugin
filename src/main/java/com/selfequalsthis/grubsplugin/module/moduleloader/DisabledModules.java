package com.selfequalsthis.grubsplugin.module.moduleloader;

import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

/**
 * Remembers the disabled modules as empty files, named after the modules, in a folder. Only the names
 * matter. Makes no Sponge calls, so it can be tested without a running server.
 */
final class DisabledModules {

	private final Path folder;

	DisabledModules(final Path folder) {
		this.folder = folder;
	}

	/**
	 * @return the names in the folder, including any that don't match a module; empty if there is no folder yet
	 * @throws IOException if the folder can't be read
	 */
	Set<String> read() throws IOException {
		final Set<String> names = new TreeSet<>();
		try (DirectoryStream<Path> files = Files.newDirectoryStream(this.folder)) {
			for (final Path file : files) {
				names.add(file.getFileName().toString());
			}
		} catch (final NoSuchFileException e) {
			return Set.of();
		} catch (final DirectoryIteratorException e) {
			throw e.getCause();
		}
		return names;
	}

	/**
	 * @return whether the file had to be created
	 * @throws IOException if there is no file for the module, and it can't be created
	 */
	boolean add(final String name) throws IOException {
		Files.createDirectories(this.folder);
		try {
			Files.createFile(this.folder.resolve(name));
			return true;
		} catch (final FileAlreadyExistsException e) {
			return false;
		}
	}

	/**
	 * @return whether there was a file to delete
	 * @throws IOException if the file can't be deleted
	 */
	boolean remove(final String name) throws IOException {
		return Files.deleteIfExists(this.folder.resolve(name));
	}
}
