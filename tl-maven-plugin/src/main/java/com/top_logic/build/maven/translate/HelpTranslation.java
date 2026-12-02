/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.translate;

import java.io.File;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.apache.maven.plugin.logging.Log;

import com.top_logic.tools.resources.FileDigest;
import com.top_logic.tools.resources.translate.Translator;

/**
 * Machine translation of the Markdown pages of a help folder.
 *
 * <p>
 * The help folder holds a folder per language. Each page ({@value #PAGE_SUFFIX} file) of the source
 * language folder is translated to the file of the same relative path in the folder of the target
 * language, see {@link PageState} for when. A translated page carries the digest of the source page
 * it was translated from in the front matter entry {@value #TRANSLATED_FROM_KEY}. A target page
 * without this entry is maintained by hand and never touched. Other files (e.g. images) are not
 * copied; the help viewer takes them from the source language.
 * </p>
 *
 * <p>
 * A link to a section of a page (<code>doc:chapter/page#section</code>, <code>page.md#section</code>
 * or <code>#section</code>) names the section by the anchor the viewer derives from the heading
 * text. Since translating a heading changes its anchor, the anchor of such a link is replaced by
 * the anchor of the heading at the same position in the target page. A translated page linking to a
 * section of a page that is translated again is therefore translated again as well.
 * </p>
 *
 * <p>
 * The pages are translated by a {@link Translator} with XML tag handling, see
 * {@link MarkdownTranslation}.
 * </p>
 */
public class HelpTranslation {

	/**
	 * Front matter key of a translated page whose value is the SHA-256 digest (hexadecimal) of the
	 * source page it was translated from.
	 */
	public static final String TRANSLATED_FROM_KEY = "translated-from";

	/** The suffix of a page. */
	public static final String PAGE_SUFFIX = ".md";

	/** The page describing a chapter folder. */
	public static final String CHAPTER_PAGE = "index.md";

	/** Scheme of a link to a page, followed by the page name relative to the help root. */
	public static final String LINK_SCHEME = "doc:";

	/** XML element enclosing a unit in a translation request. */
	public static final String UNIT_TAG = "u";

	/** Maximum size of the text of one translation request. */
	public static final int MAX_REQUEST_SIZE = 25 * 1024;

	private static final char SEPARATOR = '/';

	private static final char ANCHOR_SEPARATOR = '#';

	private static final Pattern SCHEME = Pattern.compile("[A-Za-z][A-Za-z0-9+.-]*:.*");

	private static final Pattern UNIT_RESULT =
		Pattern.compile("<" + UNIT_TAG + " " + MarkdownTranslation.INDEX_ATTRIBUTE + "=\"(\\d+)\">(.*?)</"
			+ UNIT_TAG + ">", Pattern.DOTALL);

	/**
	 * How a page of the source language relates to the file of the same path in the target
	 * language.
	 */
	public enum PageState {
		/** There is no target page, the page is translated. */
		MISSING,

		/** The target page was translated from another version of the page, it is translated again. */
		OUTDATED,

		/** The target page was translated from the current version of the page, it stays. */
		CURRENT,

		/** The target page has no {@link HelpTranslation#TRANSLATED_FROM_KEY}, it stays. */
		MAINTAINED;

		/**
		 * Whether the target page is written.
		 */
		public boolean isTranslated() {
			return this == MISSING || this == OUTDATED;
		}
	}

	private final File _helpDir;

	private final String _sourceLanguage;

	private final Log _log;

	/** The source pages by their path relative to the source language folder. */
	private final Map<String, File> _sourcePages;

	private final Map<String, String> _sourceContents = new HashMap<>();

	/**
	 * Creates a {@link HelpTranslation}.
	 *
	 * @param helpDir
	 *        The help folder with a folder per language.
	 * @param sourceLanguage
	 *        The language whose pages are translated.
	 * @param log
	 *        Receives progress and problems.
	 */
	public HelpTranslation(File helpDir, String sourceLanguage, Log log) throws IOException {
		_helpDir = helpDir;
		_sourceLanguage = sourceLanguage;
		_log = log;
		_sourcePages = listPages(languageDir(sourceLanguage));
	}

	/**
	 * The folder of the given language.
	 */
	public File languageDir(String language) {
		return new File(_helpDir, language);
	}

	/**
	 * The languages that have a folder in the help folder, except the source language.
	 */
	public List<String> getTargetLanguages() {
		List<String> result = new ArrayList<>();
		File[] dirs = _helpDir.listFiles(File::isDirectory);
		if (dirs != null) {
			for (File dir : dirs) {
				if (!dir.getName().equals(_sourceLanguage)) {
					result.add(dir.getName());
				}
			}
		}
		Collections.sort(result);
		return result;
	}

	/**
	 * The paths of the source pages relative to the source language folder.
	 */
	public Set<String> getSourcePages() {
		return Collections.unmodifiableSet(_sourcePages.keySet());
	}

	/**
	 * The state of the target page of the given source page.
	 *
	 * @param sourceDigest
	 *        The digest of the content of the source page.
	 * @param targetContent
	 *        The content of the target page, <code>null</code> if there is none.
	 */
	public static PageState state(String sourceDigest, String targetContent) {
		if (targetContent == null) {
			return PageState.MISSING;
		}
		String marker = MarkdownTranslation.getFrontMatterValue(targetContent, TRANSLATED_FROM_KEY);
		if (marker == null) {
			return PageState.MAINTAINED;
		}
		return marker.equals(sourceDigest) ? PageState.CURRENT : PageState.OUTDATED;
	}

	/**
	 * The state of each page in the given target language.
	 */
	public Map<String, PageState> states(String targetLanguage) throws IOException {
		Map<String, PageState> result = new TreeMap<>();
		for (Map.Entry<String, File> entry : _sourcePages.entrySet()) {
			String digest = FileDigest.sha256Hex(entry.getValue());
			result.put(entry.getKey(), state(digest, readTarget(targetLanguage, entry.getKey())));
		}
		return result;
	}

	/**
	 * The pages to translate to the given language.
	 *
	 * <p>
	 * Besides the pages whose {@link PageState#isTranslated() state requires it}, a translated page
	 * linking to a section of a page to translate is translated again, so that its link uses the
	 * anchor of the newly translated section heading.
	 * </p>
	 *
	 * @return The paths of the pages relative to the language folder.
	 */
	public List<String> pagesToTranslate(String targetLanguage) throws IOException {
		Map<String, PageState> states = states(targetLanguage);
		List<String> result = new ArrayList<>();
		for (Map.Entry<String, PageState> entry : states.entrySet()) {
			if (entry.getValue().isTranslated()) {
				result.add(entry.getKey());
			}
		}
		boolean changed = !result.isEmpty();
		while (changed) {
			changed = false;
			for (Map.Entry<String, PageState> entry : states.entrySet()) {
				String page = entry.getKey();
				if (entry.getValue() != PageState.CURRENT || result.contains(page)) {
					continue;
				}
				if (linksToSectionOf(page, result)) {
					result.add(page);
					changed = true;
				}
			}
		}
		Collections.sort(result);
		return result;
	}

	private boolean linksToSectionOf(String page, List<String> targets) {
		MarkdownTranslation source = new MarkdownTranslation(sourceContent(page), Set.of(TRANSLATED_FROM_KEY));
		for (String destination : source.getLinkDestinations()) {
			if (destination.indexOf(ANCHOR_SEPARATOR) < 0) {
				continue;
			}
			String target = resolvePage(page, destination);
			if (target != null && targets.contains(target)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Translates the given pages to the given language and writes them.
	 *
	 * @param translator
	 *        The translation service, used with XML tag handling.
	 * @param targetLanguage
	 *        The language to translate to.
	 * @param pages
	 *        The pages to translate, see {@link #pagesToTranslate(String)}.
	 */
	public void translate(Translator translator, String targetLanguage, List<String> pages) throws IOException {
		Map<String, MarkdownTranslation> documents = new LinkedHashMap<>();
		Map<String, List<String>> translations = new HashMap<>();
		Map<String, String> digests = new HashMap<>();
		for (String page : pages) {
			_log.info("Translating help page " + page + " to " + targetLanguage + ".");
			MarkdownTranslation document = new MarkdownTranslation(sourceContent(page), Set.of(TRANSLATED_FROM_KEY));
			documents.put(page, document);
			translations.put(page, translateUnits(translator, targetLanguage, document.getUnits()));
			digests.put(page, FileDigest.sha256Hex(_sourcePages.get(page)));
		}

		// The anchors of the headings of the target pages. Link anchors do not influence them.
		Map<String, List<String>> targetAnchors = new HashMap<>();
		for (Map.Entry<String, MarkdownTranslation> entry : documents.entrySet()) {
			String text = entry.getValue().assemble(translations.get(entry.getKey()), List.of(),
				MarkdownTranslation.KEEP_ANCHORS, new ArrayList<>());
			targetAnchors.put(entry.getKey(), MarkdownTranslation.getAnchors(text));
		}

		for (Map.Entry<String, MarkdownTranslation> entry : documents.entrySet()) {
			String page = entry.getKey();
			List<String> problems = new ArrayList<>();
			String text = entry.getValue().assemble(translations.get(page),
				List.of(TRANSLATED_FROM_KEY + MarkdownTranslation.KEY_SEPARATOR + " " + digests.get(page)),
				destination -> mapAnchor(page, destination, targetLanguage, targetAnchors),
				problems);
			for (String problem : problems) {
				_log.warn("Kept the source text in " + page + ", since its translation is broken: " + problem);
			}
			Path targetFile = new File(languageDir(targetLanguage), page).toPath();
			Files.createDirectories(targetFile.getParent());
			Files.writeString(targetFile, text, StandardCharsets.UTF_8);
		}
	}

	/**
	 * The anchor that a link of the given page to the given destination uses in the target
	 * language.
	 *
	 * @return The anchor of the heading of the target page at the position of the linked heading
	 *         in the source page, <code>null</code> to keep the anchor.
	 */
	private String mapAnchor(String page, String destination, String targetLanguage,
			Map<String, List<String>> translatedAnchors) {
		String target = resolvePage(page, destination);
		if (target == null) {
			return null;
		}
		String anchor = destination.substring(destination.indexOf(ANCHOR_SEPARATOR) + 1);
		List<String> sourceAnchors = MarkdownTranslation.getAnchors(sourceContent(target));
		int index = sourceAnchors.indexOf(anchor);
		if (index < 0) {
			return null;
		}
		List<String> targetAnchors = translatedAnchors.get(target);
		if (targetAnchors == null) {
			String targetContent;
			try {
				targetContent = readTarget(targetLanguage, target);
			} catch (IOException ex) {
				return null;
			}
			if (targetContent == null) {
				// The viewer shows the source page.
				return null;
			}
			targetAnchors = MarkdownTranslation.getAnchors(targetContent);
		}
		if (targetAnchors.size() != sourceAnchors.size()) {
			return null;
		}
		return targetAnchors.get(index);
	}

	/**
	 * The page a link of the given page leads to.
	 *
	 * @param page
	 *        The path of the page containing the link.
	 * @param destination
	 *        The link destination.
	 * @return The path of the source page the link leads to, <code>null</code> if it leads to no
	 *         page.
	 */
	String resolvePage(String page, String destination) {
		int anchorStart = destination.indexOf(ANCHOR_SEPARATOR);
		String path = anchorStart < 0 ? destination : destination.substring(0, anchorStart);
		String result;
		if (path.startsWith(LINK_SCHEME)) {
			String name = path.substring(LINK_SCHEME.length());
			result = _sourcePages.containsKey(name + PAGE_SUFFIX) ? name + PAGE_SUFFIX
				: name.isEmpty() ? CHAPTER_PAGE : name + SEPARATOR + CHAPTER_PAGE;
		} else if (path.isEmpty()) {
			result = page;
		} else if (SCHEME.matcher(path).matches() || !path.endsWith(PAGE_SUFFIX)) {
			return null;
		} else {
			int query = path.indexOf('?');
			if (query >= 0) {
				path = path.substring(0, query);
			}
			int folderEnd = page.lastIndexOf(SEPARATOR);
			result = normalize(folderEnd < 0 ? "" : page.substring(0, folderEnd), decode(path));
		}
		return result != null && _sourcePages.containsKey(result) ? result : null;
	}

	private static String decode(String path) {
		try {
			return URLDecoder.decode(path.replace("+", "%2B"), StandardCharsets.UTF_8);
		} catch (IllegalArgumentException ex) {
			return path;
		}
	}

	private static String normalize(String folder, String path) {
		List<String> segments = new ArrayList<>();
		if (!folder.isEmpty()) {
			Collections.addAll(segments, folder.split(String.valueOf(SEPARATOR)));
		}
		for (String segment : path.split(String.valueOf(SEPARATOR))) {
			if (segment.isEmpty() || segment.equals(".")) {
				continue;
			}
			if (segment.equals("..")) {
				if (segments.isEmpty()) {
					return null;
				}
				segments.remove(segments.size() - 1);
			} else {
				segments.add(segment);
			}
		}
		return String.join(String.valueOf(SEPARATOR), segments);
	}

	/**
	 * Translates the given units, as few requests as possible.
	 *
	 * @return For each unit its translation, <code>null</code> where the response lacks one.
	 */
	List<String> translateUnits(Translator translator, String targetLanguage, List<String> units) {
		List<String> result = new ArrayList<>(Collections.nCopies(units.size(), null));
		StringBuilder request = new StringBuilder();
		for (int n = 0; n < units.size(); n++) {
			String unit = "<" + UNIT_TAG + " " + MarkdownTranslation.INDEX_ATTRIBUTE + "=\"" + n + "\">"
				+ units.get(n) + "</" + UNIT_TAG + ">";
			if (request.length() > 0 && request.length() + unit.length() > MAX_REQUEST_SIZE) {
				sendRequest(translator, targetLanguage, request.toString(), result);
				request.setLength(0);
			}
			request.append(unit);
		}
		if (request.length() > 0) {
			sendRequest(translator, targetLanguage, request.toString(), result);
		}
		return result;
	}

	private void sendRequest(Translator translator, String targetLanguage, String request, List<String> result) {
		String response = translator.translate(request, _sourceLanguage, targetLanguage);
		var matcher = UNIT_RESULT.matcher(response);
		while (matcher.find()) {
			int index = Integer.parseInt(matcher.group(1));
			if (index < result.size()) {
				result.set(index, matcher.group(2));
			}
		}
	}

	private String sourceContent(String page) {
		return _sourceContents.computeIfAbsent(page, p -> {
			try {
				return Files.readString(_sourcePages.get(p).toPath(), StandardCharsets.UTF_8);
			} catch (IOException ex) {
				throw new IllegalStateException("Cannot read help page: " + _sourcePages.get(p), ex);
			}
		});
	}

	private String readTarget(String targetLanguage, String page) throws IOException {
		File file = new File(languageDir(targetLanguage), page);
		if (!file.isFile()) {
			return null;
		}
		return Files.readString(file.toPath(), StandardCharsets.UTF_8);
	}

	private static Map<String, File> listPages(File dir) throws IOException {
		Map<String, File> result = new TreeMap<>();
		if (!dir.isDirectory()) {
			return result;
		}
		Path root = dir.toPath();
		try (Stream<Path> files = Files.walk(root)) {
			files.filter(Files::isRegularFile)
				.filter(file -> file.getFileName().toString().endsWith(PAGE_SUFFIX))
				.forEach(file -> result.put(root.relativize(file).toString().replace(File.separatorChar, SEPARATOR),
					file.toFile()));
		}
		return result;
	}

}
