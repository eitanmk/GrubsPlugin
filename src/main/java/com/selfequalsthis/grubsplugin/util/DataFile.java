package com.selfequalsthis.grubsplugin.util;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Set;

import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.hocon.HoconConfigurationLoader;

/**
 * A HOCON file with a version and a fixed set of top-level sections. A failed save leaves the old file
 * as it was, and a file that couldn't be read is never overwritten. Makes no Sponge calls, so it can be
 * tested without a running server.
 */
public final class DataFile {

	private static final String VERSION_KEY = "version";
	private static final String HEADER = "Disable the module before editing this file, or your changes will be overwritten.\n"
			+ "Comments you add are lost the next time the module saves.";

	/** Reads from or writes to the root of the file. */
	@FunctionalInterface
	public interface Action {
		void run(ConfigurationNode root) throws IOException;
	}

	private final Path file;
	private final Path temporaryFile;
	private final int version;
	private final Set<String> sections;

	private boolean loaded = false;

	public DataFile(final Path file, final int version, final String... sections) {
		this.file = file;
		this.temporaryFile = file.resolveSibling(file.getFileName() + ".tmp");
		this.version = version;
		this.sections = Set.of(sections);
	}

	/**
	 * Passes the contents to the reader. They are empty if there is no file yet; it isn't created.
	 *
	 * @throws IOException if the file can't be read or isn't valid, or if the reader throws it
	 */
	public void load(final Action reader) throws IOException {
		this.loaded = false;
		reader.run(this.read());
		this.loaded = true;
	}

	/**
	 * Replaces the file with what the writer adds to an empty root. The version is added automatically.
	 *
	 * @throws IOException if the file couldn't be saved, or if the last load failed
	 */
	public void save(final Action writer) throws IOException {
		if (!this.loaded) {
			throw new IOException("Not overwriting " + this.file + ", because it was not loaded successfully");
		}

		// Convert everything before touching any file. Configurate's own save() replaces the file even if this fails.
		// The header comes from the options of the node, not from the loader that saves it.
		final CommentedConfigurationNode root = HoconConfigurationLoader.builder()
				.defaultOptions(options -> options.header(HEADER))
				.build()
				.createNode();
		root.node(VERSION_KEY).set(this.version);
		writer.run(root);
		this.validate(root);
		final StringWriter contents = new StringWriter();
		HoconConfigurationLoader.builder()
				.sink(() -> new BufferedWriter(contents))
				.build()
				.save(root);

		Files.createDirectories(this.file.toAbsolutePath().getParent());
		try (FileChannel out = FileChannel.open(this.temporaryFile,
				StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
			final ByteBuffer bytes = StandardCharsets.UTF_8.encode(contents.toString());
			while (bytes.hasRemaining()) {
				out.write(bytes);
			}
			out.force(true); // or a crash could leave the renamed file without its contents
		}
		Files.move(this.temporaryFile, this.file, StandardCopyOption.ATOMIC_MOVE);
	}

	private ConfigurationNode read() throws IOException {
		final String contents;
		try {
			contents = Files.readString(this.file);
		} catch (final NoSuchFileException e) {
			return HoconConfigurationLoader.builder().build().createNode();
		}

		final ConfigurationNode root;
		try {
			root = HoconConfigurationLoader.builder()
					.source(() -> new BufferedReader(new StringReader(contents)))
					.build()
					.load();
		} catch (final ConfigurateException e) {
			throw new IOException("Malformed file " + this.file, e);
		}
		this.validate(root);
		return root;
	}

	private void validate(final ConfigurationNode root) throws IOException {
		final Object foundVersion = root.node(VERSION_KEY).raw();
		if (!Integer.valueOf(this.version).equals(foundVersion)) {
			throw new IOException("Expected version " + this.version + " in " + this.file + " but found "
					+ (foundVersion == null ? "none" : foundVersion));
		}
		// skipping a mistyped section would delete its contents with the next save
		for (final var entry : root.childrenMap().entrySet()) {
			if (entry.getKey().equals(VERSION_KEY)) {
				continue;
			}
			if (!this.sections.contains(entry.getKey().toString())) {
				throw new IOException("Unknown name '" + entry.getKey() + "' in " + this.file);
			}
			if (!entry.getValue().isMap()) {
				throw new IOException("'" + entry.getKey() + "' is not a section in " + this.file);
			}
		}
	}
}
