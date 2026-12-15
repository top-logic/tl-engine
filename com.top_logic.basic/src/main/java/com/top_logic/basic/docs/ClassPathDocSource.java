/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.docs;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.JarURLConnection;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.top_logic.basic.io.binary.AbstractBinaryData;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.mime.MimeTypesModule;

/**
 * {@link DocSource} reading a folder on the class path: the folders of that path in all jars and
 * class output directories together.
 *
 * <p>
 * When several jars or class output directories have a file of the same path, the first one on the
 * class path wins. The {@link DocFile#module() module} of a file is the artifact of its jar, or the
 * folder of the module whose class output directory ({@code <module>/target/classes}) holds it.
 * </p>
 */
public final class ClassPathDocSource implements DocSource {

	private static final String FILE_PROTOCOL = "file";

	private static final String TARGET_DIR = "target";

	/** The name of a module jar: the artifact, then the version, which starts with a digit. */
	private static final Pattern JAR_NAME = Pattern.compile("(.+?)-\\d.*\\.jar");

	private final ClassLoader _loader;

	private final String _dir;

	/**
	 * Creates a {@link ClassPathDocSource}.
	 *
	 * @param loader
	 *        The class loader to find the folder with.
	 * @param dir
	 *        The class path folder, without leading and trailing {@code /}, e.g.
	 *        {@code META-INF/tl-docs}.
	 */
	public ClassPathDocSource(ClassLoader loader, String dir) {
		_loader = loader;
		_dir = dir;
	}

	@Override
	public Map<String, DocFile> files() throws IOException {
		Map<String, DocFile> result = new LinkedHashMap<>();
		Enumeration<URL> dirs = _loader.getResources(_dir);
		while (dirs.hasMoreElements()) {
			URL dir = dirs.nextElement();
			String module = module(dir);
			for (String path : list(dir)) {
				result.putIfAbsent(path, new DocFile(path, module, _dir + "/" + path));
			}
		}
		return result;
	}

	@Override
	public BinaryData getData(String path) {
		URL url = _loader.getResource(_dir + "/" + path);
		return url == null ? null : new ResourceData(url, path);
	}

	@Override
	public long fingerprint() throws IOException {
		long result = 1;
		Enumeration<URL> dirs = _loader.getResources(_dir);
		while (dirs.hasMoreElements()) {
			URL dir = dirs.nextElement();
			result = 31 * result + dir.toExternalForm().hashCode();
			if (FILE_PROTOCOL.equals(dir.getProtocol())) {
				Path base = path(dir);
				try (Stream<Path> files = Files.walk(base)) {
					for (Path file : (Iterable<Path>) files::iterator) {
						if (Files.isRegularFile(file)) {
							result = 31 * result + file.hashCode();
							result = 31 * result + Files.getLastModifiedTime(file).toMillis();
							result = 31 * result + Files.size(file);
						}
					}
				}
			} else {
				URLConnection connection = dir.openConnection();
				if (connection instanceof JarURLConnection jarConnection) {
					URL jarUrl = jarConnection.getJarFileURL();
					if (FILE_PROTOCOL.equals(jarUrl.getProtocol())) {
						File jar = path(jarUrl).toFile();
						result = 31 * result + jar.lastModified();
						result = 31 * result + jar.length();
					}
				}
			}
		}
		return result;
	}

	/**
	 * The files below the given directory, by path relative to it.
	 */
	private Iterable<String> list(URL dir) throws IOException {
		TreeMap<String, String> result = new TreeMap<>();
		if (FILE_PROTOCOL.equals(dir.getProtocol())) {
			Path base = path(dir);
			try (Stream<Path> files = Files.walk(base)) {
				for (Path file : (Iterable<Path>) files::iterator) {
					if (Files.isRegularFile(file)) {
						String path = base.relativize(file).toString().replace(file.getFileSystem().getSeparator(), "/");
						result.put(path, path);
					}
				}
			}
		} else {
			URLConnection connection = dir.openConnection();
			if (connection instanceof JarURLConnection jarConnection) {
				jarConnection.setUseCaches(false);
				String prefix = _dir + "/";
				try (JarFile jar = jarConnection.getJarFile()) {
					for (Enumeration<JarEntry> it = jar.entries(); it.hasMoreElements();) {
						JarEntry entry = it.nextElement();
						String entryName = entry.getName();
						if (!entry.isDirectory() && entryName.startsWith(prefix)) {
							String path = entryName.substring(prefix.length());
							result.put(path, path);
						}
					}
				}
			}
		}
		return result.keySet();
	}

	private static Path path(URL url) throws IOException {
		try {
			return Path.of(url.toURI());
		} catch (URISyntaxException ex) {
			throw new IOException("Invalid file URL: " + url, ex);
		}
	}

	/**
	 * The name of the module whose jar or class output directory holds the given directory,
	 * {@code null} if it cannot be told.
	 */
	private String module(URL dir) {
		try {
			if (FILE_PROTOCOL.equals(dir.getProtocol())) {
				// <module>/target/classes/<dir>
				Path classes = path(dir);
				for (int n = _dir.split("/").length; n > 0 && classes != null; n--) {
					classes = classes.getParent();
				}
				Path target = classes == null ? null : classes.getParent();
				if (target != null && target.getFileName().toString().equals(TARGET_DIR)
					&& target.getParent() != null) {
					return target.getParent().getFileName().toString();
				}
				return null;
			}
			URLConnection connection = dir.openConnection();
			if (connection instanceof JarURLConnection jarConnection) {
				String jar = jarConnection.getJarFileURL().getPath();
				Matcher artifact = JAR_NAME.matcher(jar.substring(jar.lastIndexOf('/') + 1));
				return artifact.matches() ? artifact.group(1) : null;
			}
		} catch (IOException | RuntimeException ex) {
			// No module to tell.
		}
		return null;
	}

	@Override
	public boolean equals(Object obj) {
		return obj instanceof ClassPathDocSource other && other._loader == _loader && other._dir.equals(_dir);
	}

	@Override
	public int hashCode() {
		return System.identityHashCode(_loader) * 31 + _dir.hashCode();
	}

	@Override
	public String toString() {
		return "classpath:" + _dir;
	}

	/**
	 * A file on the class path, read without keeping its jar open.
	 */
	private static final class ResourceData extends AbstractBinaryData {

		private final URL _url;

		private final String _name;

		private String _contentType;

		ResourceData(URL url, String name) {
			_url = url;
			_name = name;
		}

		@Override
		public InputStream getStream() throws IOException {
			URLConnection connection = _url.openConnection();
			connection.setUseCaches(false);
			return connection.getInputStream();
		}

		@Override
		public long getSize() {
			return -1;
		}

		@Override
		public String getName() {
			return _name;
		}

		@Override
		public String getContentType() {
			if (_contentType == null) {
				_contentType = MimeTypesModule.getInstance().getMimeType(_name);
			}
			return _contentType;
		}

	}

}
