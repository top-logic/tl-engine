/*
 * SPDX-FileCopyrightText: 2022 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tools.resources.translate.deepl;

import java.io.BufferedReader;
import java.io.IOError;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.StringWriter;
import java.io.UnsupportedEncodingException;
import java.io.Writer;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.ProtocolException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.top_logic.tools.resources.translate.ConnectionAuthentication;
import com.top_logic.tools.resources.translate.DetectedTranslation;
import com.top_logic.tools.resources.translate.Translator;
import com.top_logic.tools.resources.translate.deepl.protocol.Glossaries;
import com.top_logic.tools.resources.translate.deepl.protocol.Glossary;
import com.top_logic.tools.resources.translate.deepl.protocol.LanguageResult;
import com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest;
import com.top_logic.tools.resources.translate.deepl.protocol.TranslationResult;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * Implementation of the DeepL API.
 * 
 * @see Builder#build()
 */
public class DeepLTranslator implements Translator {

	private static Logger LOG = LoggerFactory.getLogger(DeepLTranslator.class);

	/** The request header carrying the credentials. */
	public static final String AUTHORIZATION = "Authorization";

	/**
	 * The authentication scheme written before the API key in the {@link #AUTHORIZATION} header.
	 */
	public static final String AUTH_SCHEME = "DeepL-Auth-Key";

	/** The usage function allows to monitor how much you translate, as well as the limits set. */
	public static final String USAGE = "usage";

	/** The languages function allows to list all supported languages of the API. */
	public static final String LANGUAGES = "/languages";

	/** Native name of the language. */
	public static final String LANGUAGE_NATIVE_NAME = "name";

	/**
	 * The translate function allows to translate texts. Synchronous call supports the following
	 * basic parameters:
	 */
	public static final String TRANSLATE = "/translate";

	/**
	 * Field of a request with the language of the text to be translated (DE, EN etc.). If it is
	 * omitted in a translation request, {@link #TRANSLATE} detects the language of the text.
	 */
	public static final String SOURCE_LANG = "source_lang";

	/** Field of a translation request carrying the texts to translate. */
	public static final String TEXT = TranslateRequest.TEXT__PROP;

	/** Field of a request with the language into which the text should be translated. */
	public static final String TARGET_LANG = "target_lang";

	/**
	 * Field of a translation request specifying the glossary to use for the translation.
	 *
	 * @see TranslateRequest#getGlossaryId()
	 */
	public static final String GLOSSARY_ID = TranslateRequest.GLOSSARY_ID__PROP;

	/**
	 * Field of a translation request controlling the splitting of the input into sentences.
	 * 
	 * @see TranslateRequest#getSplitSentences()
	 * @see Builder#getSentenceSplitting()
	 */
	public static final String SPLIT_SENTENCES = TranslateRequest.SPLIT_SENTENCES__PROP;

	/**
	 * Field of a translation request controlling XML processing.
	 * 
	 * @see TranslateRequest#getTagHandling()
	 * @see Builder#getTagHandling()
	 */
	public static final String TAG_HANDLING = TranslateRequest.TAG_HANDLING__PROP;

	/** Field of a translation request transmitting {@link Builder#getNonSplittingTags()}. */
	public static final String NON_SPLITTING_TAGS = TranslateRequest.NON_SPLITTING_TAGS__PROP;

	/** Field of a translation request transmitting {@link Builder#getOutlineDetection()}. */
	public static final String OUTLINE_DETECTION = TranslateRequest.OUTLINE_DETECTION__PROP;

	/** Field of a translation request transmitting {@link Builder#getSplittingTags()}. */
	public static final String SPLITTING_TAGS = TranslateRequest.SPLITTING_TAGS__PROP;

	/** Field of a translation request transmitting {@link Builder#getIgnoreTags()}. */
	public static final String IGNORE_TAGS = TranslateRequest.IGNORE_TAGS__PROP;

	private static final String CONTENT_TYPE = "Content-Type";

	private static final String FORM_ENCODED = "application/x-www-form-urlencoded";

	private static final String JSON = "application/json";

	/** Form field of a glossary creation request carrying the name of the glossary. */
	public static final String GLOSSARY_NAME = Glossary.NAME__PROP;

	/** Form field of a glossary creation request naming the format of {@link #ENTRIES}. */
	public static final String ENTRIES_FORMAT = "entries_format";

	/** Value of {@link #ENTRIES_FORMAT} for tab-separated values. */
	public static final String ENTRIES_FORMAT_TSV = "tsv";

	/** Form field of a glossary creation request carrying the entries of the glossary. */
	public static final String ENTRIES = "entries";

	/** Default of {@link Builder#getGlossaryMaxAge()}. */
	public static final Duration DEFAULT_GLOSSARY_MAX_AGE = Duration.ofDays(30);

	/** Number of hexadecimal digits of the checksum in a {@link #glossaryName(String, String)}. */
	public static final int CHECKSUM_LENGTH = 8;

	private static final String CHECKSUM_ALGORITHM = "SHA-256";

	private static final int MAX_REQUEST_SIZE = 30 * 1024;

	/**
	 * A glossary given by its contents.
	 *
	 * <p>
	 * At DeepL, it is stored under the name {@link DeepLTranslator#glossaryName(String, String)}
	 * of its base name and contents.
	 * </p>
	 *
	 * @param baseName
	 *        The name of the glossary without checksum, e.g. <code>tl-en-de</code>.
	 * @param contents
	 *        The entries of the glossary in tab-separated values format.
	 */
	public record GlossaryContent(String baseName, String contents) {

		/**
		 * The name of this glossary at DeepL.
		 */
		public String name() {
			return glossaryName(baseName, contents);
		}
	}

	/**
	 * Builder for {@link DeepLTranslator}s
	 */
	public static class Builder {

		private static final String GLOSSARIES_PATH = "/glossaries";

		private String _apiHost;

		private String _apiKey;

		private ConnectionAuthentication _authentication;

		private List<String> _ignoreTags = Collections.emptyList();

		private List<String> _nonSplittingTags = Collections.emptyList();

		private boolean _outlineDetection;

		private String _splitSentences = "nonewlines";

		private List<String> _splittingTags = Collections.emptyList();

		private boolean _tagHandling;

		private Map<String, Map<String, String>> _glossaryNames = Collections.emptyMap();

		private Map<String, Map<String, GlossaryContent>> _glossaryContents = Collections.emptyMap();

		private Duration _glossaryMaxAge = DEFAULT_GLOSSARY_MAX_AGE;

		private boolean _glossariesRequired;

		/**
		 * Gets the host of the translation API. Use the official {@link URL}, otherwise consider to
		 * be put on a blacklist.
		 */
		public String getApiHost() {
			return _apiHost;
		}

		/**
		 * @see #getApiHost()
		 */
		public void setApiHost(String apiHost) {
			_apiHost = apiHost;
		}

		/**
		 * Gets the API authentication key. Keep it secret, because translations are not free.
		 *
		 * <p>
		 * The key is sent in the {@link DeepLTranslator#AUTHORIZATION} header with the scheme
		 * {@link DeepLTranslator#AUTH_SCHEME}, unless an {@link #getAuthentication()
		 * authentication} is set.
		 * </p>
		 */
		public String getApiKey() {
			return _apiKey;
		}

		/**
		 * @see #getApiKey()
		 */
		public void setApiKey(String apiKey) {
			_apiKey = apiKey;
		}

		/**
		 * How the requests to the API are authenticated.
		 *
		 * <p>
		 * When set, the {@link #getApiKey() API key} is not used.
		 * </p>
		 */
		public ConnectionAuthentication getAuthentication() {
			return _authentication;
		}

		/**
		 * @see #getAuthentication()
		 */
		public void setAuthentication(ConnectionAuthentication authentication) {
			_authentication = authentication;
		}

		private ConnectionAuthentication authentication() {
			if (_authentication != null) {
				return _authentication;
			}
			if (isEmpty(_apiKey)) {
				return ConnectionAuthentication.NONE;
			}
			return ConnectionAuthentication.header(AUTHORIZATION, AUTH_SCHEME + " " + _apiKey);
		}

		/** Comma-separated list of XML tags that indicate text not to be translated. */
		public List<String> getIgnoreTags() {
			return _ignoreTags;
		}

		/** @see #getIgnoreTags() */
		public void setIgnoreTags(List<String> ignoreTags) {
			_ignoreTags = ignoreTags;
		}

		/** Comma-separated list of XML tags which never split sentences. */
		public List<String> getNonSplittingTags() {
			return _nonSplittingTags;
		}

		/** @see #getNonSplittingTags() */
		public void setNonSplittingTags(List<String> nonSplittingTags) {
			_nonSplittingTags = nonSplittingTags;
		}

		/** Whether automatic outline detection is enabled. */
		public boolean getOutlineDetection() {
			return _outlineDetection;
		}

		/** @see #getOutlineDetection() */
		public void setOutlineDetection(boolean outlineDetection) {
			_outlineDetection = outlineDetection;
		}

		/** Controls splitting of input into sentences. */
		public String getSentenceSplitting() {
			return _splitSentences;
		}

		/** @see #getSentenceSplitting() */
		public void setSplitSentences(String splitSentences) {
			_splitSentences = splitSentences;
		}

		/** Comma-separated list of XML tags which always cause splits. */
		public List<String> getSplittingTags() {
			return _splittingTags;
		}

		/** @see #getSplittingTags() */
		public void setSplittingTags(List<String> splittingTags) {
			_splittingTags = splittingTags;
		}

		/** Whether XML processing is enabled. */
		public boolean getTagHandling() {
			return _tagHandling;
		}

		/** @see #getTagHandling() */
		public void setTagHandling(boolean tagHandling) {
			_tagHandling = tagHandling;
		}

		/**
		 * The options of a translation request, without text, languages and glossary.
		 */
		private TranslateRequest createTranslateOptions() {
			TranslateRequest options = TranslateRequest.create();
			options.setSplitSentences(isEmpty(_splitSentences) ? null : _splitSentences);
			if (getTagHandling()) {
				options.setTagHandling("xml");
			}
			options.setOutlineDetection(getOutlineDetection());
			options.setNonSplittingTags(getNonSplittingTags());
			options.setSplittingTags(getSplittingTags());
			options.setIgnoreTags(getIgnoreTags());
			return options;
		}

		/**
		 * Creates a new {@link Translator} with the current configuration options.
		 */
		public DeepLTranslator build() {
			return new DeepLTranslator(
				authentication(),
				url(LANGUAGES), url(TRANSLATE), createTranslateOptions(),
				url(GLOSSARIES_PATH), id -> url(GLOSSARIES_PATH + '/' + id), _glossaryNames, _glossaryContents,
				_glossaryMaxAge, _glossariesRequired);
		}

		private URL url(String path) {
			StringBuilder url = new StringBuilder();
			url.append(getApiHost());
			url.append(path);
			try {
				return new URL(url.toString());
			} catch (MalformedURLException ex) {
				throw new IllegalArgumentException("Invalid URL: " + url, ex);
			}
		}

		/**
		 * Source language mapped to target language mapped to the glossary name to use for that
		 * translation direction.
		 */
		public Map<String, Map<String, String>> getGlossaryNames() {
			return _glossaryNames;
		}

		/**
		 * @see #getGlossaryNames()
		 */
		public void setGlossaries(Map<String, Map<String, String>> glossaries) {
			_glossaryNames = glossaries;
		}

		/**
		 * Source language mapped to target language mapped to the contents of the glossary to use
		 * for that translation direction.
		 *
		 * <p>
		 * Before the first translation in such a direction, the translator ensures that DeepL has
		 * the glossary, see {@link DeepLTranslator#ensureGlossary(String, String, String, String)}.
		 * For a direction given here, an entry of {@link #getGlossaryNames()} is not used.
		 * </p>
		 */
		public Map<String, Map<String, GlossaryContent>> getGlossaryContents() {
			return _glossaryContents;
		}

		/**
		 * @see #getGlossaryContents()
		 */
		public void setGlossaryContents(Map<String, Map<String, GlossaryContent>> glossaryContents) {
			_glossaryContents = glossaryContents;
		}

		/**
		 * The age after which a glossary of an earlier contents of a
		 * {@link #getGlossaryContents() glossary given by contents} is deleted at DeepL.
		 *
		 * @see DeepLTranslator#ensureGlossary(String, String, String, String)
		 */
		public Duration getGlossaryMaxAge() {
			return _glossaryMaxAge;
		}

		/**
		 * @see #getGlossaryMaxAge()
		 */
		public void setGlossaryMaxAge(Duration glossaryMaxAge) {
			_glossaryMaxAge = glossaryMaxAge;
		}

		/**
		 * Whether a glossary of {@link #getGlossaryNames()} that does not exist at DeepL is an
		 * error.
		 *
		 * <p>
		 * If not set, a translation in the direction of such a glossary is done without glossary.
		 * </p>
		 */
		public boolean getGlossariesRequired() {
			return _glossariesRequired;
		}

		/**
		 * @see #getGlossariesRequired()
		 */
		public void setGlossariesRequired(boolean glossariesRequired) {
			_glossariesRequired = glossariesRequired;
		}
	}

	private final URL _languagesLookupUrl;

	private final URL _translateUrl;

	private final TranslateRequest _translateOptions;

	/**
	 * Map from source language to target language to the glossary name to use for this combination.
	 */
	private final Map<String, Map<String, String>> _glossaryNameIndex;

	/**
	 * Map from source language to target language to the contents of the glossary to use for this
	 * combination.
	 */
	private final Map<String, Map<String, GlossaryContent>> _glossaryContentIndex;

	private final Duration _glossaryMaxAge;

	private final boolean _glossariesRequired;

	private Map<String, String> _glossaryIdIndex;

	/**
	 * IDs of the glossaries ensured by {@link #ensureGlossary(String, String, String, String)},
	 * indexed by their names.
	 */
	private final Map<String, String> _ensuredGlossaryIds = new HashMap<>();

	private URL _glossariesLookupUrl;

	private Function<String, URL> _glossaryUrl;

	private final ConnectionAuthentication _authentication;

	/**
	 * Creates a {@link DeepLTranslator}.
	 * 
	 * @param authentication
	 *        Adds the credentials to each request.
	 * @param translateUrl
	 *        The URL of the translate function.
	 * @param translateOptions
	 *        The options of each translation request. Text, languages and glossary are set per
	 *        request.
	 * @param glossaryNameIndex
	 *        Mapping of source language to target language to name of the glossary to use for this
	 *        translation direction.
	 * @param glossaryContentIndex
	 *        Mapping of source language to target language to the contents of the glossary to use
	 *        for this translation direction, see {@link Builder#getGlossaryContents()}.
	 * @param glossaryMaxAge
	 *        See {@link Builder#getGlossaryMaxAge()}.
	 * @param glossariesRequired
	 *        See {@link Builder#getGlossariesRequired()}.
	 */
	public DeepLTranslator(ConnectionAuthentication authentication, URL languagesLookupURL, URL translateUrl,
			TranslateRequest translateOptions, URL glossariesLookupUrl,
			Function<String, URL> glossaryDeleteUrl,
			Map<String, Map<String, String>> glossaryNameIndex,
			Map<String, Map<String, GlossaryContent>> glossaryContentIndex, Duration glossaryMaxAge,
			boolean glossariesRequired) {
		_authentication = authentication;
		_languagesLookupUrl = languagesLookupURL;
		_translateUrl = translateUrl;
		_translateOptions = translateOptions;
		_glossariesLookupUrl = glossariesLookupUrl;
		_glossaryUrl = glossaryDeleteUrl;
		_glossaryNameIndex = glossaryNameIndex;
		_glossaryContentIndex = glossaryContentIndex;
		_glossaryMaxAge = glossaryMaxAge;
		_glossariesRequired = glossariesRequired;
	}

	/**
	 * The URL to use for translation.
	 */
	public URL getTranslateUrl() {
		return _translateUrl;
	}

	/**
	 * The URl, where glossaries are hosted.
	 */
	public URL getGlossariesLookupUrl() {
		return _glossariesLookupUrl;
	}

	@Override
	public String translate(String text, String sourceLanguage, String targetLanguage) {
		return getTranslationText(requestTranslation(text, sourceLanguage, targetLanguage));
	}

	@Override
	public DetectedTranslation translateDetecting(String text, String targetLanguage) {
		List<com.top_logic.tools.resources.translate.deepl.protocol.Translation> tuples =
			requestTranslation(text, null, targetLanguage);
		String detected = tuples.isEmpty() ? null : tuples.get(0).getDetectedSourceLanguage();
		return new DetectedTranslation(getTranslationText(tuples),
			isEmpty(detected) ? null : normalizeLanguage(detected), targetLanguage);
	}

	private List<com.top_logic.tools.resources.translate.deepl.protocol.Translation> requestTranslation(String text,
			String sourceLanguage, String targetLanguage) {
		try {
			TranslateRequest request = buildTranslateRequest(text, sourceLanguage, targetLanguage);
			return parseTranslationResult(request("POST", _translateUrl, JSON, toJson(request)));
		} catch (IOException ex) {
			throw new IOError(ex);
		}
	}

	/**
	 * Creates or updates a glossary.
	 *
	 * @param source
	 *        The source language of the glossary.
	 * @param target
	 *        The destination language of the glossary.
	 * @param name
	 *        The name of the glossary. If a glossary with the same name already exists, it is
	 *        deleted first.
	 * @param contents
	 *        The contents of the glossary in tab-separated values format.
	 * @return The ID of the created glossary.
	 */
	public String createGlossary(String source, String target, String name, String contents)
			throws ProtocolException, UnsupportedEncodingException, IOException {

		Glossaries glossaries = requestGlossaries();
		for (Glossary existing : glossaries.getGlossaries()) {
			if (name.equals(existing.getName())) {
				URL url = _glossaryUrl.apply(existing.getGlossaryId());
				LOG.info("Deleting old glossary entry " + toString(existing) + ".");
				request("DELETE", url, null, null);
			}
		}

		return postGlossary(source, target, name, contents);
	}

	/**
	 * Makes sure that DeepL has the glossary with the given contents.
	 *
	 * <p>
	 * The glossary is stored under the name {@link #glossaryName(String, String)} of the given base
	 * name and contents. If DeepL has no glossary of this name, it is created. No other glossary is
	 * replaced, so translators of different contents of the same glossary do not interfere.
	 * </p>
	 *
	 * <p>
	 * Glossaries of the same base name but another checksum, which are older than
	 * {@link Builder#getGlossaryMaxAge()}, are deleted. A glossary deleted this way that is still
	 * in use is created again by its next user.
	 * </p>
	 *
	 * @param source
	 *        The source language of the glossary.
	 * @param target
	 *        The destination language of the glossary.
	 * @param baseName
	 *        The name of the glossary without checksum.
	 * @param contents
	 *        The contents of the glossary in tab-separated values format.
	 * @return The ID of the glossary.
	 */
	public synchronized String ensureGlossary(String source, String target, String baseName, String contents)
			throws IOException {
		String name = glossaryName(baseName, contents);
		String ensuredId = _ensuredGlossaryIds.get(name);
		if (ensuredId != null) {
			return ensuredId;
		}

		Glossaries glossaries = requestGlossaries();
		String id = null;
		for (Glossary existing : glossaries.getGlossaries()) {
			if (name.equals(existing.getName())) {
				id = existing.getGlossaryId();
				LOG.info("Using glossary " + toString(existing) + ".");
				break;
			}
		}
		if (id == null) {
			id = postGlossary(source, target, name, contents);
		}
		_ensuredGlossaryIds.put(name, id);

		deleteOutdatedGlossaries(glossaries, baseName, name);
		return id;
	}

	private void deleteOutdatedGlossaries(Glossaries glossaries, String baseName, String currentName) {
		Pattern checksumNames = Pattern.compile(Pattern.quote(baseName) + "-[0-9a-f]{" + CHECKSUM_LENGTH + "}");
		Instant limit = Instant.now().minus(_glossaryMaxAge);
		for (Glossary existing : glossaries.getGlossaries()) {
			String name = existing.getName();
			if (name == null || name.equals(currentName) || !checksumNames.matcher(name).matches()) {
				continue;
			}
			Instant created = parseTime(existing.getCreationTime());
			if (created == null) {
				LOG.warn("Glossary " + toString(existing) + " has no valid creation time '"
					+ existing.getCreationTime() + "', not deleted.");
				continue;
			}
			if (!created.isBefore(limit)) {
				continue;
			}
			LOG.info("Deleting outdated glossary " + toString(existing) + " created " + created + ".");
			try {
				request("DELETE", _glossaryUrl.apply(existing.getGlossaryId()), null, null);
			} catch (IOException | RuntimeException ex) {
				// Another translator may have deleted it in the meantime.
				LOG.warn("Deleting glossary " + toString(existing) + " failed: " + ex.getMessage());
			}
		}
	}

	private static Instant parseTime(String time) {
		if (isEmpty(time)) {
			return null;
		}
		try {
			return Instant.parse(time);
		} catch (DateTimeParseException ex) {
			return null;
		}
	}

	private String postGlossary(String source, String target, String name, String contents) throws IOException {
		Writer writer = new StringWriter();

		writeField(writer, GLOSSARY_NAME, encode(name));
		writer.append('&');
		writeField(writer, SOURCE_LANG, source);
		writer.append('&');
		writeField(writer, TARGET_LANG, target);
		writer.append('&');
		writeField(writer, ENTRIES_FORMAT, ENTRIES_FORMAT_TSV);
		writer.append('&');
		writeField(writer, ENTRIES, encode(contents));

		String result = request("POST", _glossariesLookupUrl, FORM_ENCODED, writer.toString());
		Glossary glossary = Glossary.readGlossary(json(result));

		LOG.info("Created glossary " + toString(glossary) + ".");

		return glossary.getGlossaryId();
	}

	/**
	 * The name of a glossary at DeepL, formed from its base name and a checksum of its contents.
	 *
	 * @param baseName
	 *        The name of the glossary without checksum, e.g. <code>tl-en-de</code>.
	 * @param contents
	 *        The contents of the glossary.
	 * @return The base name followed by a dash and the first {@link #CHECKSUM_LENGTH} hexadecimal
	 *         digits of the SHA-256 checksum of the UTF-8 encoded contents, e.g.
	 *         <code>tl-en-de-3f9a2c1e</code>.
	 */
	public static String glossaryName(String baseName, String contents) {
		MessageDigest digest;
		try {
			digest = MessageDigest.getInstance(CHECKSUM_ALGORITHM);
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("No " + CHECKSUM_ALGORITHM + " support.", ex);
		}
		String checksum = HexFormat.of().formatHex(digest.digest(contents.getBytes(StandardCharsets.UTF_8)));
		return baseName + "-" + checksum.substring(0, CHECKSUM_LENGTH);
	}

	private TranslateRequest buildTranslateRequest(String text, String sourceLanguage, String targetLanguage)
			throws IOException {
		checkRequestSize(text);
		String glossaryId = getGlossaryId(sourceLanguage, targetLanguage);
		LOG.debug("Requesting translation " + sourceLanguage + " -> " + targetLanguage
			+ (glossaryId == null ? "" : " with glossary " + glossaryId) + ".");
		return TranslateRequest.create()
			.addText(text)
			.setSourceLang(isEmpty(sourceLanguage) ? null : sourceLanguage)
			.setTargetLang(targetLanguage)
			.setGlossaryId(glossaryId)
			.setSplitSentences(_translateOptions.getSplitSentences())
			.setTagHandling(_translateOptions.getTagHandling())
			.setOutlineDetection(_translateOptions.isOutlineDetection())
			.setNonSplittingTags(_translateOptions.getNonSplittingTags())
			.setSplittingTags(_translateOptions.getSplittingTags())
			.setIgnoreTags(_translateOptions.getIgnoreTags());
	}

	private static String toJson(TranslateRequest request) throws IOException {
		StringW out = new StringW();
		try (JsonWriter json = new JsonWriter(out)) {
			request.writeTo(json);
		}
		return out.toString();
	}

	/**
	 * The ID of the glossary in use for the translation from source to target language.
	 *
	 * @return The glossary ID, <code>null</code> if no glossary is configured for this direction,
	 *         or if a glossary configured by name does not exist at DeepL and
	 *         {@link Builder#getGlossariesRequired()} is not set.
	 * @throws IllegalStateException
	 *         If the configured glossary cannot be created, or if a glossary configured by name
	 *         does not exist at DeepL and {@link Builder#getGlossariesRequired()} is set.
	 */
	private synchronized String getGlossaryId(String sourceLanguage, String targetLanguage) throws IOException {
		GlossaryContent content =
			_glossaryContentIndex.getOrDefault(sourceLanguage, Collections.emptyMap()).get(targetLanguage);
		if (content != null) {
			try {
				return ensureGlossary(sourceLanguage, targetLanguage, content.baseName(), content.contents());
			} catch (IOException | RuntimeException ex) {
				throw new IllegalStateException("Cannot create glossary '" + content.name() + "' for "
					+ sourceLanguage + " -> " + targetLanguage + ": " + ex.getMessage(), ex);
			}
		}

		String glossaryName =
			_glossaryNameIndex.getOrDefault(sourceLanguage, Collections.emptyMap()).get(targetLanguage);
		if (glossaryName == null) {
			return null;
		}

		String id = glossaryIdIndex().get(glossaryName);
		if (id == null && _glossariesRequired) {
			throw new IllegalStateException("Glossary '" + glossaryName + "' for " + sourceLanguage + " -> "
				+ targetLanguage + " does not exist at DeepL.");
		}
		return id;
	}

	private Map<String, String> glossaryIdIndex() throws IOException {
		if (_glossaryIdIndex == null) {
			Glossaries glossaries = requestGlossaries();
	
			Map<String, String> idIndex = new HashMap<>();
			for (var glossary : glossaries.getGlossaries()) {
				idIndex.put(glossary.getName(), glossary.getGlossaryId());
			}
	
			_glossaryIdIndex = idIndex;
		}
		return _glossaryIdIndex;
	}

	private String toString(Glossary glossary) {
		return glossary.getName() + "(" + glossary.getGlossaryId() + ") for " + glossary.getSourceLang() + " -> "
			+ glossary.getTargetLang();
	}

	private Glossaries requestGlossaries() throws IOException {
		String result = get(_glossariesLookupUrl);
		return Glossaries.readGlossaries(json(result));
	}

	private static String getTranslationText(
			List<com.top_logic.tools.resources.translate.deepl.protocol.Translation> tuples) {
		StringBuilder translation = new StringBuilder();
		for (com.top_logic.tools.resources.translate.deepl.protocol.Translation tuple : tuples) {
			String translatedText = tuple.getText();
			translation.append(translatedText);
		}
		return translation.toString();
	}

	/**
	 * Parses a {@link TranslationResult} message.
	 */
	public static List<com.top_logic.tools.resources.translate.deepl.protocol.Translation> parseTranslationResult(
			String json) throws IOException {
		TranslationResult translationResult =
			TranslationResult.readTranslationResult(json(json));
		return translationResult.getTranslations();
	}

	private static JsonReader json(String json) {
		return new JsonReader(new StringR(json));
	}

	/**
	 * Retrieves the response of a GET request to the given URL.
	 */
	private String get(URL url) throws IOException {
		return request("GET", url, null, null);
	}

	/**
	 * Sends a request and returns the response body.
	 *
	 * <p>
	 * Each attempt is authenticated at the moment it is sent. An answer
	 * {@link HttpURLConnection#HTTP_UNAUTHORIZED} {@link ConnectionAuthentication#invalidate()
	 * invalidates} the credentials, and the request is sent once more with fresh ones.
	 * </p>
	 *
	 * @param contentType
	 *        The media type of the body, <code>null</code> if there is no body.
	 * @param body
	 *        The request body, <code>null</code> for none.
	 */
	private String request(String method, URL url, String contentType, String body)
			throws IOException, ProtocolException, UnsupportedEncodingException {
		boolean renewed = false;
		while (true) {
			HttpURLConnection connection = openConnection(method, url);
			if (body != null) {
				connection.setRequestProperty(CONTENT_TYPE, contentType);
				connection.setDoOutput(true);
				try (OutputStream output = connection.getOutputStream()) {
					output.write(body.getBytes(StandardCharsets.UTF_8));
				}
			}
			int responseCode = connection.getResponseCode();
			if (responseCode == HttpURLConnection.HTTP_UNAUTHORIZED) {
				_authentication.invalidate();
				if (!renewed) {
					renewed = true;
					connection.disconnect();
					LOG.info("DeepL rejected the credentials, retrying with fresh ones.");
					continue;
				}
			}
			return retrieveResponse(connection, responseCode);
		}
	}

	private String encode(String name) {
		return URLEncoder.encode(name, StandardCharsets.UTF_8);
	}

	private void writeField(Writer writer, String property, String value) throws IOException {
		writer.write(property);
		writer.write('=');
		writer.write(value);
	}

	private HttpURLConnection openConnection(String method, URL url) throws IOException, ProtocolException {
		HttpURLConnection connection = (HttpURLConnection) url.openConnection();
		connection.setRequestMethod(method);
		_authentication.authenticate(connection);
		return connection;
	}

	private String retrieveResponse(HttpURLConnection connection, int responseCode) throws IOException {
		if (responseCode >= 200 && responseCode < 300) {
			return readResponse(connection);
		} else {
			throw handleError(responseCode);
		}
	}

	private RuntimeException handleError(int responseCode) {
		String message = getErrorMessage(responseCode);
		throw new RuntimeException("HTTP/" + responseCode + ": " + message);
	}

	private String readResponse(HttpURLConnection connection) throws IOException {
		StringBuilder response = new StringBuilder();
		try (BufferedReader reader =
			new BufferedReader(new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
			String line;
			while ((line = reader.readLine()) != null) {
				response.append(line);
			}
			reader.close();
		}
		connection.disconnect();
		return response.toString();
	}

	/**
	 * Checks the given request size.
	 */
	private static void checkRequestSize(String text) {
		if (text == null) {
			throw new IllegalArgumentException("No text to translate.");
		}
		int requestSize = text.length();
		if (requestSize == 0) {
			throw new IllegalArgumentException("Empty request.");
		}
		if (requestSize > MAX_REQUEST_SIZE) {
			throw new IllegalArgumentException("Request exceeds maximum size: " + requestSize);
		}
	}

	private static String getErrorMessage(int code) {
		switch (code) {
			case 400:
				return "Bad request";
			case 401:
				return "Credentials rejected";
			case 403:
				return "Authorization failed";
			case 404:
				return "The requested resource could not be found";
			case 413:
				return "The request size exceeds the limit";
			case 429:
				return "Too many requests";
			case 456:
				return "Quota exceeded";
			case 503:
				return "Resource currently unavailable";
		}
		if (code >= 500) {
			return "Internal error";
		}
		return "";
	}

	@Override
	public List<String> getSupportedLanguages() {
		List<String> languages = new ArrayList<>();

		try {
			String result = get(_languagesLookupUrl);
			JsonReader json = json(result);
			json.beginArray();
			while (json.hasNext()) {
				LanguageResult languageResult = LanguageResult.readLanguageResult(json);
				String language = languageResult.getLanguage();
				languages.add(normalizeLanguage(language));
			}
			json.endArray();
		} catch (Exception ex) {
			throw new RuntimeException(ex);
		}
		return languages;
	}

	/**
	 * The supported language should correspond to the language of a locale, since the question of
	 * supporting a language is really a question of supporting a locale language.
	 * 
	 * @see Locale#getLanguage()
	 */
	private static String normalizeLanguage(String language) {
		return new Locale(language).getLanguage();
	}

	/**
	 * Check if a String is empty, i.e. null or <code>""</code>.
	 *
	 * @return true, if the String is null or <code>""</code>.
	 */
	public static final boolean isEmpty(CharSequence aString) {
		return ((aString == null) || aString.length() == 0);
	}
}
