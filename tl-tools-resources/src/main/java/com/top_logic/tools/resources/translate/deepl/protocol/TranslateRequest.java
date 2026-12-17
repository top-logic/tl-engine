package com.top_logic.tools.resources.translate.deepl.protocol;

/**
 * Body of a request to the <code>translate</code> API call.
 *
 * <p>
 * DeepL accepts the parameters of a translation only in the request body, not as query parameters.
 * </p>
 */
public interface TranslateRequest extends de.haumacher.msgbuf.data.DataObject {

	/**
	 * Creates a {@link com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest} instance.
	 */
	static com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest create() {
		return new com.top_logic.tools.resources.translate.deepl.protocol.impl.TranslateRequest_Impl();
	}

	/** Identifier for the {@link com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest} type in JSON format. */
	String TRANSLATE_REQUEST__TYPE = "TranslateRequest";

	/** @see #getText() */
	String TEXT__PROP = "text";

	/** @see #getSourceLang() */
	String SOURCE_LANG__PROP = "source_lang";

	/** @see #getTargetLang() */
	String TARGET_LANG__PROP = "target_lang";

	/** @see #getGlossaryId() */
	String GLOSSARY_ID__PROP = "glossary_id";

	/** @see #getSplitSentences() */
	String SPLIT_SENTENCES__PROP = "split_sentences";

	/** @see #getTagHandling() */
	String TAG_HANDLING__PROP = "tag_handling";

	/** @see #isOutlineDetection() */
	String OUTLINE_DETECTION__PROP = "outline_detection";

	/** @see #getNonSplittingTags() */
	String NON_SPLITTING_TAGS__PROP = "non_splitting_tags";

	/** @see #getSplittingTags() */
	String SPLITTING_TAGS__PROP = "splitting_tags";

	/** @see #getIgnoreTags() */
	String IGNORE_TAGS__PROP = "ignore_tags";

	/**
	 * The texts to translate.
	 */
	java.util.List<String> getText();

	/**
	 * @see #getText()
	 */
	com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setText(java.util.List<? extends String> value);

	/**
	 * Adds a value to the {@link #getText()} list.
	 */
	com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest addText(String value);

	/**
	 * Removes a value from the {@link #getText()} list.
	 */
	void removeText(String value);

	/**
	 * Language of the text to be translated, <code>null</code> to let DeepL detect it.
	 */
	String getSourceLang();

	/**
	 * @see #getSourceLang()
	 */
	com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setSourceLang(String value);

	/**
	 * Checks, whether {@link #getSourceLang()} has a value.
	 */
	boolean hasSourceLang();

	/**
	 * The language into which the text is translated.
	 */
	String getTargetLang();

	/**
	 * @see #getTargetLang()
	 */
	com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setTargetLang(String value);

	/**
	 * The ID of the glossary to use, <code>null</code> for none.
	 *
	 * <p>
	 * A glossary requires {@link #getSourceLang()} to be set, and its language pair must match the
	 * language pair of the request.
	 * </p>
	 */
	String getGlossaryId();

	/**
	 * @see #getGlossaryId()
	 */
	com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setGlossaryId(String value);

	/**
	 * Checks, whether {@link #getGlossaryId()} has a value.
	 */
	boolean hasGlossaryId();

	/**
	 * How the input is split into sentences: <code>0</code> (no splitting at all),
	 * <code>1</code> (on interpunction and on newlines) or <code>nonewlines</code> (on interpunction
	 * only), <code>null</code> for the default of DeepL.
	 */
	String getSplitSentences();

	/**
	 * @see #getSplitSentences()
	 */
	com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setSplitSentences(String value);

	/**
	 * Checks, whether {@link #getSplitSentences()} has a value.
	 */
	boolean hasSplitSentences();

	/**
	 * The kind of tags in the text, currently only <code>xml</code>, <code>null</code> to translate
	 * the text as plain text.
	 */
	String getTagHandling();

	/**
	 * @see #getTagHandling()
	 */
	com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setTagHandling(String value);

	/**
	 * Checks, whether {@link #getTagHandling()} has a value.
	 */
	boolean hasTagHandling();

	/**
	 * Whether the outline of an XML text is detected automatically.
	 */
	boolean isOutlineDetection();

	/**
	 * @see #isOutlineDetection()
	 */
	com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setOutlineDetection(boolean value);

	/**
	 * XML tags which never split sentences.
	 */
	java.util.List<String> getNonSplittingTags();

	/**
	 * @see #getNonSplittingTags()
	 */
	com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setNonSplittingTags(java.util.List<? extends String> value);

	/**
	 * Adds a value to the {@link #getNonSplittingTags()} list.
	 */
	com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest addNonSplittingTag(String value);

	/**
	 * Removes a value from the {@link #getNonSplittingTags()} list.
	 */
	void removeNonSplittingTag(String value);

	/**
	 * XML tags which always cause sentence splits.
	 */
	java.util.List<String> getSplittingTags();

	/**
	 * @see #getSplittingTags()
	 */
	com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setSplittingTags(java.util.List<? extends String> value);

	/**
	 * Adds a value to the {@link #getSplittingTags()} list.
	 */
	com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest addSplittingTag(String value);

	/**
	 * Removes a value from the {@link #getSplittingTags()} list.
	 */
	void removeSplittingTag(String value);

	/**
	 * XML tags whose contents is not translated.
	 */
	java.util.List<String> getIgnoreTags();

	/**
	 * @see #getIgnoreTags()
	 */
	com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setIgnoreTags(java.util.List<? extends String> value);

	/**
	 * Adds a value to the {@link #getIgnoreTags()} list.
	 */
	com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest addIgnoreTag(String value);

	/**
	 * Removes a value from the {@link #getIgnoreTags()} list.
	 */
	void removeIgnoreTag(String value);

	/** Reads a new instance from the given reader. */
	static com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest readTranslateRequest(de.haumacher.msgbuf.json.JsonReader in) throws java.io.IOException {
		com.top_logic.tools.resources.translate.deepl.protocol.impl.TranslateRequest_Impl result = new com.top_logic.tools.resources.translate.deepl.protocol.impl.TranslateRequest_Impl();
		result.readContent(in);
		return result;
	}

}
