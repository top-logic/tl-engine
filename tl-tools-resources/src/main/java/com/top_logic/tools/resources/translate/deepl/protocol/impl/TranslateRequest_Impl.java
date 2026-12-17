package com.top_logic.tools.resources.translate.deepl.protocol.impl;

/**
 * Implementation of {@link com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest}.
 */
public class TranslateRequest_Impl extends de.haumacher.msgbuf.data.AbstractDataObject implements com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest {

	private final java.util.List<String> _text = new java.util.ArrayList<>();

	private String _sourceLang = null;

	private String _targetLang = "";

	private String _glossaryId = null;

	private String _splitSentences = null;

	private String _tagHandling = null;

	private boolean _outlineDetection = false;

	private final java.util.List<String> _nonSplittingTags = new java.util.ArrayList<>();

	private final java.util.List<String> _splittingTags = new java.util.ArrayList<>();

	private final java.util.List<String> _ignoreTags = new java.util.ArrayList<>();

	/**
	 * Creates a {@link TranslateRequest_Impl} instance.
	 *
	 * @see com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest#create()
	 */
	public TranslateRequest_Impl() {
		super();
	}

	@Override
	public final java.util.List<String> getText() {
		return _text;
	}

	@Override
	public com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setText(java.util.List<? extends String> value) {
		internalSetText(value);
		return this;
	}

	/** Internal setter for {@link #getText()} without chain call utility. */
	protected final void internalSetText(java.util.List<? extends String> value) {
		_text.clear();
		_text.addAll(value);
	}

	@Override
	public com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest addText(String value) {
		internalAddText(value);
		return this;
	}

	/** Implementation of {@link #addText(String)} without chain call utility. */
	protected final void internalAddText(String value) {
		_text.add(value);
	}

	@Override
	public final void removeText(String value) {
		_text.remove(value);
	}

	@Override
	public final String getSourceLang() {
		return _sourceLang;
	}

	@Override
	public com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setSourceLang(String value) {
		internalSetSourceLang(value);
		return this;
	}

	/** Internal setter for {@link #getSourceLang()} without chain call utility. */
	protected final void internalSetSourceLang(String value) {
		_sourceLang = value;
	}

	@Override
	public final boolean hasSourceLang() {
		return _sourceLang != null;
	}

	@Override
	public final String getTargetLang() {
		return _targetLang;
	}

	@Override
	public com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setTargetLang(String value) {
		internalSetTargetLang(value);
		return this;
	}

	/** Internal setter for {@link #getTargetLang()} without chain call utility. */
	protected final void internalSetTargetLang(String value) {
		_targetLang = value;
	}

	@Override
	public final String getGlossaryId() {
		return _glossaryId;
	}

	@Override
	public com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setGlossaryId(String value) {
		internalSetGlossaryId(value);
		return this;
	}

	/** Internal setter for {@link #getGlossaryId()} without chain call utility. */
	protected final void internalSetGlossaryId(String value) {
		_glossaryId = value;
	}

	@Override
	public final boolean hasGlossaryId() {
		return _glossaryId != null;
	}

	@Override
	public final String getSplitSentences() {
		return _splitSentences;
	}

	@Override
	public com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setSplitSentences(String value) {
		internalSetSplitSentences(value);
		return this;
	}

	/** Internal setter for {@link #getSplitSentences()} without chain call utility. */
	protected final void internalSetSplitSentences(String value) {
		_splitSentences = value;
	}

	@Override
	public final boolean hasSplitSentences() {
		return _splitSentences != null;
	}

	@Override
	public final String getTagHandling() {
		return _tagHandling;
	}

	@Override
	public com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setTagHandling(String value) {
		internalSetTagHandling(value);
		return this;
	}

	/** Internal setter for {@link #getTagHandling()} without chain call utility. */
	protected final void internalSetTagHandling(String value) {
		_tagHandling = value;
	}

	@Override
	public final boolean hasTagHandling() {
		return _tagHandling != null;
	}

	@Override
	public final boolean isOutlineDetection() {
		return _outlineDetection;
	}

	@Override
	public com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setOutlineDetection(boolean value) {
		internalSetOutlineDetection(value);
		return this;
	}

	/** Internal setter for {@link #isOutlineDetection()} without chain call utility. */
	protected final void internalSetOutlineDetection(boolean value) {
		_outlineDetection = value;
	}

	@Override
	public final java.util.List<String> getNonSplittingTags() {
		return _nonSplittingTags;
	}

	@Override
	public com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setNonSplittingTags(java.util.List<? extends String> value) {
		internalSetNonSplittingTags(value);
		return this;
	}

	/** Internal setter for {@link #getNonSplittingTags()} without chain call utility. */
	protected final void internalSetNonSplittingTags(java.util.List<? extends String> value) {
		_nonSplittingTags.clear();
		_nonSplittingTags.addAll(value);
	}

	@Override
	public com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest addNonSplittingTag(String value) {
		internalAddNonSplittingTag(value);
		return this;
	}

	/** Implementation of {@link #addNonSplittingTag(String)} without chain call utility. */
	protected final void internalAddNonSplittingTag(String value) {
		_nonSplittingTags.add(value);
	}

	@Override
	public final void removeNonSplittingTag(String value) {
		_nonSplittingTags.remove(value);
	}

	@Override
	public final java.util.List<String> getSplittingTags() {
		return _splittingTags;
	}

	@Override
	public com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setSplittingTags(java.util.List<? extends String> value) {
		internalSetSplittingTags(value);
		return this;
	}

	/** Internal setter for {@link #getSplittingTags()} without chain call utility. */
	protected final void internalSetSplittingTags(java.util.List<? extends String> value) {
		_splittingTags.clear();
		_splittingTags.addAll(value);
	}

	@Override
	public com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest addSplittingTag(String value) {
		internalAddSplittingTag(value);
		return this;
	}

	/** Implementation of {@link #addSplittingTag(String)} without chain call utility. */
	protected final void internalAddSplittingTag(String value) {
		_splittingTags.add(value);
	}

	@Override
	public final void removeSplittingTag(String value) {
		_splittingTags.remove(value);
	}

	@Override
	public final java.util.List<String> getIgnoreTags() {
		return _ignoreTags;
	}

	@Override
	public com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest setIgnoreTags(java.util.List<? extends String> value) {
		internalSetIgnoreTags(value);
		return this;
	}

	/** Internal setter for {@link #getIgnoreTags()} without chain call utility. */
	protected final void internalSetIgnoreTags(java.util.List<? extends String> value) {
		_ignoreTags.clear();
		_ignoreTags.addAll(value);
	}

	@Override
	public com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest addIgnoreTag(String value) {
		internalAddIgnoreTag(value);
		return this;
	}

	/** Implementation of {@link #addIgnoreTag(String)} without chain call utility. */
	protected final void internalAddIgnoreTag(String value) {
		_ignoreTags.add(value);
	}

	@Override
	public final void removeIgnoreTag(String value) {
		_ignoreTags.remove(value);
	}

	@Override
	public final void writeTo(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		writeContent(out);
	}

	@Override
	protected void writeFields(de.haumacher.msgbuf.json.JsonWriter out) throws java.io.IOException {
		super.writeFields(out);
		out.name(TEXT__PROP);
		out.beginArray();
		for (String x : getText()) {
			out.value(x);
		}
		out.endArray();
		if (hasSourceLang()) {
			out.name(SOURCE_LANG__PROP);
			out.value(getSourceLang());
		}
		out.name(TARGET_LANG__PROP);
		out.value(getTargetLang());
		if (hasGlossaryId()) {
			out.name(GLOSSARY_ID__PROP);
			out.value(getGlossaryId());
		}
		if (hasSplitSentences()) {
			out.name(SPLIT_SENTENCES__PROP);
			out.value(getSplitSentences());
		}
		if (hasTagHandling()) {
			out.name(TAG_HANDLING__PROP);
			out.value(getTagHandling());
		}
		out.name(OUTLINE_DETECTION__PROP);
		out.value(isOutlineDetection());
		out.name(NON_SPLITTING_TAGS__PROP);
		out.beginArray();
		for (String x : getNonSplittingTags()) {
			out.value(x);
		}
		out.endArray();
		out.name(SPLITTING_TAGS__PROP);
		out.beginArray();
		for (String x : getSplittingTags()) {
			out.value(x);
		}
		out.endArray();
		out.name(IGNORE_TAGS__PROP);
		out.beginArray();
		for (String x : getIgnoreTags()) {
			out.value(x);
		}
		out.endArray();
	}

	@Override
	protected void readField(de.haumacher.msgbuf.json.JsonReader in, String field) throws java.io.IOException {
		switch (field) {
			case TEXT__PROP: {
				java.util.List<String> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in));
				}
				in.endArray();
				setText(newValue);
			}
			break;
			case SOURCE_LANG__PROP: setSourceLang(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case TARGET_LANG__PROP: setTargetLang(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case GLOSSARY_ID__PROP: setGlossaryId(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case SPLIT_SENTENCES__PROP: setSplitSentences(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case TAG_HANDLING__PROP: setTagHandling(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in)); break;
			case OUTLINE_DETECTION__PROP: setOutlineDetection(in.nextBoolean()); break;
			case NON_SPLITTING_TAGS__PROP: {
				java.util.List<String> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in));
				}
				in.endArray();
				setNonSplittingTags(newValue);
			}
			break;
			case SPLITTING_TAGS__PROP: {
				java.util.List<String> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in));
				}
				in.endArray();
				setSplittingTags(newValue);
			}
			break;
			case IGNORE_TAGS__PROP: {
				java.util.List<String> newValue = new java.util.ArrayList<>();
				in.beginArray();
				while (in.hasNext()) {
					newValue.add(de.haumacher.msgbuf.json.JsonUtil.nextStringOptional(in));
				}
				in.endArray();
				setIgnoreTags(newValue);
			}
			break;
			default: super.readField(in, field);
		}
	}

}
