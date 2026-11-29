/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.wysiwyg;

import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import jakarta.activation.MimeType;
import jakarta.activation.MimeTypeParseException;
import jakarta.servlet.http.Part;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import com.top_logic.basic.Logger;
import com.top_logic.basic.encryption.SecureRandomService;
import com.top_logic.basic.exception.I18NException;
import com.top_logic.basic.html.SafeHTML;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.image.util.ImageUtils;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.DataProvider;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactParam;
import com.top_logic.layout.react.control.button.ButtonDisplayMode;
import com.top_logic.layout.react.control.button.CommandPlacement;
import com.top_logic.layout.react.control.form.I18NLocalizedFieldModel;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.layout.ReactToolbarControl;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ObservingChannels;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.command.CommandScope;
import com.top_logic.layout.view.command.ToolbarBuilder;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.layout.view.command.ViewCommands;
import com.top_logic.layout.view.form.AttributeFieldModel;
import com.top_logic.layout.wysiwyg.ui.HTMLTextExtractor;
import com.top_logic.layout.wysiwyg.ui.StructuredText;
import com.top_logic.layout.wysiwyg.ui.TLObjectLinkUtil;
import com.top_logic.layout.wysiwyg.ui.i18n.I18NStructuredTextUtil;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.util.error.TopLogicException;

import de.haumacher.msgbuf.data.DataObject;

/**
 * React WYSIWYG editor control for {@code tl.model.wysiwyg:Html} attributes.
 *
 * <p>
 * Renders the {@code TLWysiwygEditor} React component backed by {@code TipTap}. Converts between
 * {@link StructuredText} (server model) and HTML strings (client). Serves embedded images via
 * {@link DataProvider} and accepts image uploads via {@link UploadHandler}.
 * </p>
 *
 * <p>
 * Beside its formatting buttons, the editor's toolbar carries the commands it was created with.
 * They run in a context of their own, derived from the one the editor is displayed in: they see
 * the channels of that view, plus the editor's insertion channel where one is named. Text written
 * to that channel is inserted at the cursor.
 * </p>
 *
 * <p>
 * An image embedded in the text is stored in its source as a reference {@code <img src="ref:name">}
 * (see {@link I18NStructuredTextUtil#getImageRefID(String)}), where {@code name} is the key of the
 * image in {@link StructuredText#getImages()}. The HTML sent to the client carries a download URL
 * {@code <img src="/react-api/data?controlId=...&key=name">} in place of such a reference, and a
 * download URL in the HTML received from the client is turned back into the reference. A plain
 * {@code <img src="name">} naming an image of the text is shown as well and stored as a reference
 * after the next edit.
 * </p>
 *
 * <p>
 * An editor {@link #setTextOnly(boolean) for text only} edits a model holding the HTML source as
 * {@link String}. Such a text cannot store images, so the editor offers no image upload. An editor
 * {@link #setSourceEditing(boolean) with source editing} offers switching between the formatted
 * text and its HTML source.
 * </p>
 *
 * <p>
 * A text received from the client is stored only if it passes the application's HTML safety check
 * ({@link SafeHTML}), see {@link #setCheckHtml(boolean)}. A stored text that the check refuses is
 * shown as plain text.
 * </p>
 *
 * <p>
 * An {@link TLObjectLinkUtil#TL_OBJECT object link} whose object the current user may not discover
 * reaches the client as a placeholder without label, link and identity, see
 * {@link TLObjectLinkUtil#maskLinks(String, java.util.function.Function)}. The placeholder holds a
 * token of this editor. A text received from the client gets back the link of each token it holds,
 * so that saving keeps each hidden link that the user did not delete.
 * </p>
 *
 * <p>
 * An editor {@link #setMentions(List) with mentions} tells the client their trigger characters in
 * {@link #MENTIONS}. While a mention is typed, the client asks for the objects matching the text
 * typed after the trigger with the command {@link MentionArguments#COMMAND}, sending nothing but
 * the trigger and that text, and receives them in {@link #MENTION_OPTIONS}.
 * </p>
 */
public class ReactWysiwygControl extends ReactFormFieldControl implements UploadHandler, DataProvider {

	/**
	 * Command sent when the user follows an {@link TLObjectLinkUtil#TL_OBJECT object link} in
	 * displayed content.
	 */
	private static final String CMD_SHOW_OBJECT_LINK = "showObjectLink";

	/**
	 * The {@link #CMD_SHOW_OBJECT_LINK} argument naming the object to display.
	 */
	private static final String ARG_HREF = "href";

	/**
	 * State holding the toolbar of configured commands, a child control the client renders beside
	 * the editor's formatting buttons.
	 *
	 * <p>
	 * Absent while the editor has no command placed in a toolbar, which is how the client knows
	 * to render its own buttons alone.
	 * </p>
	 */
	private static final String TOOLBAR = "toolbar";

	/**
	 * State asking the client to insert markup at the cursor, an object holding {@link #INSERT_SEQ}
	 * and {@link #INSERT_HTML}.
	 *
	 * <p>
	 * A request, not a value: it is set for one insertion and taken back as soon as the client
	 * reports the text it produced. See {@link #applyRawClientValue(Object)}.
	 * </p>
	 */
	private static final String INSERT = "insert";

	/**
	 * Field of {@link #INSERT} counting the insertions, so that inserting the same markup twice is
	 * two requests and not one.
	 */
	private static final String INSERT_SEQ = "seq";

	/** Field of {@link #INSERT} holding the markup to insert at the cursor. */
	private static final String INSERT_HTML = "html";

	/**
	 * State telling whether the editor offers uploading images, absent for an editor that does.
	 *
	 * @see #setTextOnly(boolean)
	 */
	private static final String IMAGES = "images";

	/**
	 * State telling whether the editor offers switching to the HTML source of the text.
	 *
	 * @see #setSourceEditing(boolean)
	 */
	public static final String SOURCE_EDITING = "sourceEditing";

	/**
	 * State listing the {@link #setMentions(List) mentions} the editor offers, each an object
	 * holding {@link #MENTION_TRIGGER} and {@link #MENTION_PRESENTATION}; absent for an editor
	 * offering none.
	 */
	public static final String MENTIONS = "mentions";

	/** Field of a {@link #MENTIONS} entry holding the trigger character of the mention. */
	public static final String MENTION_TRIGGER = "trigger";

	/**
	 * Field of a {@link #MENTIONS} entry holding the {@link MentionPresentation#getExternalName()
	 * external name} of the presentation of a reference inserted by the mention.
	 */
	public static final String MENTION_PRESENTATION = "presentation";

	/**
	 * State holding the answer to the last {@link MentionArguments#COMMAND} command, an object
	 * holding {@link #OPTIONS_TRIGGER}, {@link #OPTIONS_QUERY} and {@link #OPTIONS_ENTRIES}.
	 *
	 * <p>
	 * The trigger and the query the answer is computed for are part of it, so that the client can
	 * tell an outdated answer from the one to the text currently typed.
	 * </p>
	 */
	public static final String MENTION_OPTIONS = "mentionOptions";

	/** Field of {@link #MENTION_OPTIONS} holding the trigger character the answer is for. */
	public static final String OPTIONS_TRIGGER = "trigger";

	/** Field of {@link #MENTION_OPTIONS} holding the query the answer is for. */
	public static final String OPTIONS_QUERY = "query";

	/**
	 * Field of {@link #MENTION_OPTIONS} listing the objects offered, each an object holding
	 * {@link #ENTRY_LABEL} and {@link #ENTRY_LINK}.
	 */
	public static final String OPTIONS_ENTRIES = "entries";

	/** Field of an {@link #OPTIONS_ENTRIES} entry holding the label of the object. */
	public static final String ENTRY_LABEL = "label";

	/**
	 * Field of an {@link #OPTIONS_ENTRIES} entry holding the destination of a link to the object,
	 * the {@link TLObjectLinkUtil#getLinkDestination(TLObject, String) href} of an
	 * {@link TLObjectLinkUtil#TL_OBJECT object link}.
	 */
	public static final String ENTRY_LINK = "link";

	/**
	 * The types of the images an editor takes by upload: the raster formats a browser shows, which
	 * {@link ImageUtils#getImageMimeType(com.top_logic.basic.io.BinaryContent)} recognizes by their
	 * content.
	 *
	 * <p>
	 * The client offers the same types (<code>IMAGE_MIME_TYPES</code> in <code>ImageFiles.ts</code>).
	 * </p>
	 */
	public static final Set<String> IMAGE_TYPES = Set.of("image/png", "image/jpeg", "image/gif");

	/** The element of an image in the text. */
	private static final String IMG = "img";

	/** The attribute of an {@link #IMG} naming its source. */
	private static final String SRC = "src";

	/** Path of the download URLs the images are served under by {@link #getDownloadData(String)}. */
	private static final String DATA_PATH = "/react-api/data?";

	/** Parameter of a download URL naming the image, the last parameter of the URL. */
	private static final String KEY_PARAM = "&key=";

	/** Start of every download URL of this editor, up to the query parameters. */
	private final String _dataUrlBase;

	/** Start of the download URL of an image, followed by the image key. */
	private final String _imageUrlPrefix;

	private StructuredText _shadowCopy;

	/**
	 * The channel whose text is inserted at the cursor, or {@code null} where the configuration
	 * named none.
	 */
	private final DefaultViewChannel _insertChannel;

	/** Number of insertions requested so far, the value of {@link #INSERT_SEQ}. */
	private int _insertions;

	/** Whether the model holds the HTML source as {@link String}, see {@link #setTextOnly(boolean)}. */
	private boolean _textOnly;

	/** Whether the editor applies the HTML safety check, see {@link #setCheckHtml(boolean)}. */
	private boolean _checkHtml = true;

	/**
	 * Whether the next stored text that the HTML safety check refuses is reported as a warning.
	 * Further refusals of this editor are logged at the debug level, see {@link #reportRefusal()}.
	 */
	private boolean _warnRefusal = true;

	/** The mentions the editor offers by their trigger characters, see {@link #setMentions(List)}. */
	private Map<String, Mention> _mentions = Map.of();

	/**
	 * The markup of each object link the client received masked, by the token of its placeholder.
	 *
	 * <p>
	 * A token is a random value that no other editor hands out and that cannot be guessed, so that
	 * a placeholder copied from another editor brings in nothing. A token is valid for the object
	 * whose text the editor shows: a text that the client sends after the server changed the value
	 * still gets its links back. When the editor shows the text of another object, it forgets all
	 * tokens, see {@link #forgetTokensOfOtherObject()}. An editor of a value that is no attribute of
	 * an object has no object to bind its tokens to: it forgets them when the server sets another
	 * value, see {@link #handleModelValueChanged(FieldModel, Object, Object)}.
	 * </p>
	 */
	private final Map<String, String> _maskedLinks = new HashMap<>();

	/**
	 * The tokens of {@link #_maskedLinks} by the occurrence and the markup of the link.
	 *
	 * <p>
	 * A link keeps its token when the text is sent again, so that the client's text stays valid. Two
	 * equal links within one text as the server sends it get tokens of their own, so that the
	 * client cannot tell that they name the same object. A link of markup inserted at the cursor
	 * gets a fresh token, see {@link #insertAtCursor(String)}.
	 * </p>
	 */
	private final Map<String, String> _maskTokens = new HashMap<>();

	/**
	 * The object whose text the tokens of {@link #_maskedLinks} are handed out for, see
	 * {@link #forgetTokensOfOtherObject()}.
	 */
	private Object _tokenOwner;

	/**
	 * Whether the editor applies a text of the client to the model, so that a change of the model
	 * value is no value that the server sets.
	 */
	private boolean _applyingClientText;

	/**
	 * Creates a {@link ReactWysiwygControl} that formats text and offers no commands of its own.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param model
	 *        The field model holding the {@link StructuredText} value.
	 */
	public ReactWysiwygControl(ReactContext context, FieldModel model) {
		this(context, model, List.of(), List.of(), null);
	}

	/**
	 * Creates a {@link ReactWysiwygControl} {@link #setTextOnly(boolean) for text only}, which
	 * offers no commands of its own.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param model
	 *        The field model holding the HTML source as {@link String}.
	 * @param sourceEditing
	 *        Whether the editor offers switching to the HTML source, see
	 *        {@link #setSourceEditing(boolean)}.
	 */
	public static ReactWysiwygControl forText(ReactContext context, FieldModel model, boolean sourceEditing) {
		ReactWysiwygControl editor = new ReactWysiwygControl(context, model);
		editor.setTextOnly(true);
		editor.setSourceEditing(sourceEditing);
		return editor;
	}

	/**
	 * Creates a {@link ReactWysiwygControl}.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param model
	 *        The field model holding the {@link StructuredText} value.
	 * @param commands
	 *        The commands the toolbar offers beside the formatting buttons; those placed in a
	 *        toolbar are rendered.
	 * @param commandConfigs
	 *        The configurations the commands were created from, in the same order.
	 * @param insertChannel
	 *        Name of the channel whose text is inserted at the cursor, or {@code null} for an
	 *        editor whose commands write no text.
	 */
	public ReactWysiwygControl(ReactContext context, FieldModel model, List<ViewCommand> commands,
			List<ViewCommand.Config> commandConfigs, String insertChannel) {
		super(context, model, "TLWysiwygEditor");

		_dataUrlBase = context.getContextPath() + DATA_PATH;
		_imageUrlPrefix = _dataUrlBase + "controlId=" + getID()
			+ "&windowName=" + context.getWindowName() + KEY_PARAM;

		initShadowCopy();
		putState(FieldState.VALUE__PROP, clientValue(extractHtml(_shadowCopy)));

		_insertChannel = insertChannel == null ? null : new DefaultViewChannel(insertChannel);
		if (_insertChannel != null) {
			_insertChannel.addListener((sender, oldValue, newValue) -> textWritten(newValue));
			ObservingChannels.observeWhileDisplayed(this, List.of(_insertChannel), context);
		}

		if (commands.isEmpty()) {
			return;
		}
		if (!(context instanceof ViewContext viewContext)) {
			// The commands name the channels they work on, and outside a view there are none to
			// name. Nothing can be built that would run.
			Logger.warn("Editor commands are configured outside a view and are therefore not offered.",
				ReactWysiwygControl.class);
			return;
		}

		createToolbar(_insertChannel == null ? viewContext
			: viewContext.withLocalChannel(insertChannel, _insertChannel), commands, commandConfigs);
	}

	/**
	 * Offers the given commands in the editor's own toolbar, as far as they are placed in one.
	 *
	 * <p>
	 * The buttons show their icon alone and their label as tooltip, the presentation of the
	 * formatting buttons they stand beside. A command asking for a presentation of its own keeps
	 * it.
	 * </p>
	 */
	private void createToolbar(ViewContext context, List<ViewCommand> commands,
			List<ViewCommand.Config> commandConfigs) {
		List<ViewCommandModel> models = ViewCommands.buildCommandModels(context, commands, commandConfigs);
		ReactToolbarControl toolbar = ToolbarBuilder.build(context, new CommandScope(models),
			CommandPlacement.TOOLBAR, CommandCliqueService.getInstance(), ButtonDisplayMode.ICON_ONLY);
		if (toolbar == null) {
			return;
		}
		putState(TOOLBAR, toolbar);
		ViewCommands.registerLifecycle(context, models, this);
	}

	/**
	 * The channel whose text the editor inserts at the cursor, {@code null} where the
	 * configuration named none.
	 *
	 * <p>
	 * The editor registers it beside the channels of the view its commands see, so that writing
	 * markup there is the same as a command of the editor producing it.
	 * </p>
	 */
	public ViewChannel getInsertChannel() {
		return _insertChannel;
	}

	/**
	 * Inserts the text a command wrote to the {@link #getInsertChannel() insertion channel}.
	 *
	 * <p>
	 * The channel is cleared afterwards, so that writing the same markup again is another
	 * insertion rather than a value the channel already holds.
	 * </p>
	 */
	private void textWritten(Object written) {
		if (written == null) {
			return;
		}
		if (!(written instanceof String html)) {
			Logger.warn("Insertion channel was written " + written.getClass().getName()
				+ ", which is no markup to insert.", ReactWysiwygControl.class);
			return;
		}
		insertAtCursor(html);
		_insertChannel.set(null);
	}

	/**
	 * Whether the edited model holds the HTML source of the text as {@link String} rather than a
	 * {@link StructuredText}.
	 */
	public boolean isTextOnly() {
		return _textOnly;
	}

	/**
	 * Sets whether the edited model holds the HTML source of the text as {@link String} rather
	 * than a {@link StructuredText}.
	 *
	 * <p>
	 * A text held as {@link String} has no place for images, so an editor for text only offers no
	 * image upload.
	 * </p>
	 */
	public void setTextOnly(boolean textOnly) {
		_textOnly = textOnly;
		putState(IMAGES, textOnly ? Boolean.FALSE : null);
	}

	/**
	 * Whether the editor offers switching between the formatted text and its HTML source.
	 */
	public boolean isSourceEditing() {
		return getState(SOURCE_EDITING) == Boolean.TRUE;
	}

	/**
	 * Sets whether the editor offers switching between the formatted text and its HTML source.
	 *
	 * <p>
	 * The source is edited as it is: markup the formatted view cannot show is kept as long as the
	 * text is not changed in the formatted view.
	 * </p>
	 */
	public void setSourceEditing(boolean sourceEditing) {
		putState(SOURCE_EDITING, sourceEditing ? Boolean.TRUE : null);
	}

	/**
	 * Whether a text received from the client is stored only if it passes the application's HTML
	 * safety check ({@link SafeHTML}), and a stored text that the check refuses is shown as plain
	 * text.
	 */
	public boolean isCheckHtml() {
		return _checkHtml;
	}

	/**
	 * Sets whether a text received from the client is stored only if it passes the application's
	 * HTML safety check ({@link SafeHTML}), and a stored text that the check refuses is shown as
	 * plain text.
	 *
	 * <p>
	 * A text the check rejects is not stored: the field reports the problem the check finds and
	 * keeps its last accepted value, while the editor still shows the rejected text.
	 * </p>
	 *
	 * <p>
	 * An editor without the check trusts the writers of its texts: it shows each stored text as
	 * HTML. The value the client shows follows a change of this setting.
	 * </p>
	 *
	 * <p>
	 * An editor checks the text unless told otherwise.
	 * </p>
	 */
	public void setCheckHtml(boolean checkHtml) {
		if (checkHtml == _checkHtml) {
			return;
		}
		_checkHtml = checkHtml;
		putState(FieldState.VALUE__PROP, clientValue(extractHtml(_shadowCopy)));
	}

	/**
	 * The ways of referring to objects the editor offers by typing a trigger character.
	 *
	 * @see #setMentions(List)
	 */
	public Collection<Mention> getMentions() {
		return _mentions.values();
	}

	/**
	 * Sets the ways of referring to objects the editor offers by typing a trigger character.
	 *
	 * @param mentions
	 *        The mentions, each with a trigger character of its own. A mention whose trigger an
	 *        earlier one uses is ignored.
	 */
	public void setMentions(List<Mention> mentions) {
		Map<String, Mention> byTrigger = new LinkedHashMap<>();
		List<Map<String, Object>> announced = new ArrayList<>();
		for (Mention mention : mentions) {
			if (byTrigger.putIfAbsent(mention.getTrigger(), mention) != null) {
				Logger.warn("Ignoring a second mention with the trigger '" + mention.getTrigger() + "'.",
					ReactWysiwygControl.class);
				continue;
			}
			Map<String, Object> entry = new LinkedHashMap<>();
			entry.put(MENTION_TRIGGER, mention.getTrigger());
			entry.put(MENTION_PRESENTATION, mention.getPresentation().getExternalName());
			announced.add(entry);
		}
		_mentions = byTrigger;

		Object tx = beginUpdate();
		putState(MENTIONS, announced.isEmpty() ? null : announced);
		putState(MENTION_OPTIONS, null);
		commitUpdate(tx);
	}

	/**
	 * Handles the command {@link MentionArguments#COMMAND}: computes the objects the mention with
	 * the given trigger offers for the given query and sends them to the client in
	 * {@link #MENTION_OPTIONS}, together with the trigger and query they are computed for.
	 *
	 * <p>
	 * Computing the objects leaves the value of the field alone. A trigger of no mention of the
	 * editor is answered with no objects. When the function of the mention fails, the client
	 * receives no objects and the failure is reported.
	 * </p>
	 */
	@ReactCommandHandler(value = MentionArguments.COMMAND, technical = true)
	void handleMention(MentionArguments args) {
		String trigger = args.getTrigger();
		String query = args.getQuery() == null ? "" : args.getQuery();

		List<Map<String, Object>> entries = new ArrayList<>();
		TopLogicException failure = null;
		Mention mention = trigger == null ? null : _mentions.get(trigger);
		if (mention != null) {
			try {
				for (TLObject object : mention.options(editedObject(), query)) {
					Map<String, Object> entry = new LinkedHashMap<>();
					entry.put(ENTRY_LABEL, MetaLabelProvider.INSTANCE.getLabel(object));
					entry.put(ENTRY_LINK, TLObjectLinkUtil.getLinkDestination(object, null));
					entries.add(entry);
				}
			} catch (RuntimeException ex) {
				Logger.error("Failed to compute the objects for the mention '" + trigger + query + "'.", ex,
					ReactWysiwygControl.class);
				entries.clear();
				failure = new TopLogicException(I18NConstants.ERROR_MENTION_FAILED);
			}
		}

		Map<String, Object> answer = new LinkedHashMap<>();
		answer.put(OPTIONS_TRIGGER, trigger);
		answer.put(OPTIONS_QUERY, query);
		answer.put(OPTIONS_ENTRIES, entries);
		putState(MENTION_OPTIONS, answer);
		if (failure != null) {
			throw failure;
		}
	}

	/**
	 * The object the edited text is an attribute of, {@code null} for a field editing no attribute
	 * of an object.
	 */
	private Object editedObject() {
		FieldModel model = getFieldModel();
		if (model instanceof I18NLocalizedFieldModel localized) {
			model = localized.getDelegate();
		}
		return model instanceof AttributeFieldModel attributeModel ? attributeModel.getObject() : null;
	}

	private void initShadowCopy() {
		_shadowCopy = toStructuredText(getFieldModel().getValue());
	}

	/**
	 * A copy of the given model value as {@link StructuredText}, an empty text for no value.
	 */
	private static StructuredText toStructuredText(Object value) {
		if (value instanceof StructuredText text) {
			return text.copy();
		}
		if (value instanceof String source) {
			return new StructuredText(source);
		}
		return new StructuredText();
	}

	/**
	 * Sends the new value to the client.
	 *
	 * <p>
	 * When the server sets another value and the editor edits no attribute of an object, the editor
	 * forgets the tokens of the former value, so that their number does not grow while the editor
	 * lives. The client receives the new value with new tokens. A text that the client sent with a
	 * token of the former value brings in no link for it.
	 * </p>
	 */
	@Override
	protected void handleModelValueChanged(FieldModel source, Object oldValue, Object newValue) {
		if (!_applyingClientText && tokenOwner() == null && !Objects.equals(oldValue, newValue)) {
			forgetTokens();
		}
		_shadowCopy = toStructuredText(newValue);
		putState(FieldState.VALUE__PROP, clientValue(extractHtml(_shadowCopy)));
	}

	/**
	 * The visible text of the given HTML value, since the editor shows a placeholder as plain text.
	 *
	 * <p>
	 * A link to an object that the current user may not discover shows the placeholder of a masked
	 * element.
	 * </p>
	 */
	@Override
	protected String formatElement(Object value) {
		if (value == null) {
			return null;
		}
		String source = toStructuredText(value).getSourceCode();
		StructuredText masked = new StructuredText(TLObjectLinkUtil.maskLinks(source, null));
		return HTMLTextExtractor.INSTANCE.getLabel(masked);
	}

	@Override
	protected Object parseClientValue(Object rawValue) {
		return toModelValue(toStoredHtml(rawValue != null ? rawValue.toString() : ""));
	}

	/**
	 * The model value for the given HTML in the form it is stored in, see
	 * {@link #toStoredHtml(String)}.
	 */
	private Object toModelValue(String cleanHtml) {
		if (isVisuallyEmpty(cleanHtml)) {
			// An emptied editor means "no value": normalize to null so emptiness checks (e.g. a
			// mandatory constraint) treat the field like a cleared text input rather than
			// accepting markup skeletons such as an empty paragraph.
			_shadowCopy.setSourceCode("");
			return null;
		}
		_shadowCopy.setSourceCode(cleanHtml);
		if (_textOnly) {
			return cleanHtml;
		}
		return _shadowCopy.copy();
	}

	/**
	 * Whether the given HTML renders without any visible content: no text and no embedded media
	 * (the editor represents an empty document as markup skeletons like {@code <p></p>}).
	 */
	private static boolean isVisuallyEmpty(String html) {
		if (html.isEmpty()) {
			return true;
		}
		Document document = Jsoup.parseBodyFragment(html);
		return document.text().trim().isEmpty()
			&& document.select("img, table, iframe, video, audio, hr").isEmpty();
	}

	@Override
	public BinaryData getDownloadData(String key) {
		if (_shadowCopy == null || key == null) {
			return null;
		}
		return _shadowCopy.getImages().get(key);
	}

	/**
	 * Takes the uploaded images into the text and asks the client to insert them at the cursor.
	 *
	 * <p>
	 * All images of one upload are inserted by one {@link #insertAtCursor(String) insertion}, one
	 * after the other, each referenced by its download URL. Every file must be an image of one of
	 * the {@link #IMAGE_TYPES}, both by the type it claims and by its content; otherwise the upload
	 * is rejected as a whole and nothing of it is taken.
	 * </p>
	 */
	@Override
	public DataObject handleUpload(DisplayContext context, Collection<Part> parts) {
		Map<String, BinaryData> uploaded = new LinkedHashMap<>();
		for (Part part : parts) {
			String submittedFileName = part.getSubmittedFileName();
			if (submittedFileName == null || submittedFileName.isEmpty()) {
				// Skip non-file parts (controlId, windowName).
				continue;
			}
			BinaryData imageData;
			try {
				imageData = BinaryDataFactory.createUploadData(part);
				checkImage(submittedFileName, imageData);
			} catch (IOException ex) {
				throw new TopLogicException(I18NConstants.ERROR_IMAGE_UPLOAD_FAILED, ex);
			}
			uploaded.put(submittedFileName, imageData);
		}
		if (uploaded.isEmpty()) {
			return null;
		}
		StringBuilder images = new StringBuilder();
		for (Map.Entry<String, BinaryData> image : uploaded.entrySet()) {
			String key = uniqueImageKey(image.getKey());
			_shadowCopy.addImage(key, image.getValue());
			images.append(new Element(IMG).attr(SRC, imageUrl(key)).outerHtml());
		}
		insertAtCursor(images.toString());
		return null;
	}

	/**
	 * Rejects uploaded data that is no image of one of the {@link #IMAGE_TYPES}, judged by the
	 * content type the client claims and by the content itself.
	 */
	private static void checkImage(String fileName, BinaryData data) throws IOException {
		if (!isImageType(baseType(data.getContentType())) || !isImageType(ImageUtils.getImageMimeType(data))) {
			throw new TopLogicException(I18NConstants.ERROR_UNSUPPORTED_IMAGE_TYPE__NAME.fill(fileName));
		}
	}

	private static boolean isImageType(String contentType) {
		return contentType != null && IMAGE_TYPES.contains(contentType);
	}

	/**
	 * The given content type without its parameters, <code>null</code> if it is no content type.
	 */
	private static String baseType(String contentType) {
		if (contentType == null) {
			return null;
		}
		try {
			return new MimeType(contentType).getBaseType();
		} catch (MimeTypeParseException ex) {
			return null;
		}
	}

	/**
	 * The URL the client downloads the image with the given key of the text from, see
	 * {@link #getDownloadData(String)}.
	 */
	private String imageUrl(String key) {
		return _imageUrlPrefix + URLEncoder.encode(key, StandardCharsets.UTF_8);
	}

	/**
	 * Replaces the image references in {@code <img src>} with download URLs for the client.
	 *
	 * <p>
	 * A reference {@code ref:name} and a plain {@code name} both become the download URL of the
	 * image {@code name}, provided the text has such an image. Any other source is left as it is.
	 * </p>
	 */
	private String rewriteImageUrls(String html) {
		if (html == null || html.isEmpty()) {
			return html;
		}
		Map<String, BinaryData> images = _shadowCopy.getImages();
		Document doc = Jsoup.parse(html);
		doc.outputSettings().prettyPrint(false);
		Elements imgs = doc.select(IMG + "[" + SRC + "]");
		for (Element img : imgs) {
			String src = img.attr(SRC);
			String key = I18NStructuredTextUtil.isImageReference(src)
				? I18NStructuredTextUtil.getImageID(src)
				: src;
			if (images.containsKey(key)) {
				img.attr(SRC, imageUrl(key));
			}
		}
		return doc.body().html();
	}

	/**
	 * Replaces the download URLs in {@code <img src>} with the image references they stand for.
	 */
	private String stripImageUrls(String html) {
		if (html == null || html.isEmpty()) {
			return html;
		}
		Document doc = Jsoup.parse(html);
		doc.outputSettings().prettyPrint(false);
		Elements imgs = doc.select(IMG + "[" + SRC + "]");
		for (Element img : imgs) {
			String src = img.attr(SRC);
			if (!src.startsWith(_dataUrlBase)) {
				continue;
			}
			int keyIndex = src.indexOf(KEY_PARAM);
			if (keyIndex >= 0) {
				String key = src.substring(keyIndex + KEY_PARAM.length());
				int ampIndex = key.indexOf('&');
				if (ampIndex >= 0) {
					key = key.substring(0, ampIndex);
				}
				img.attr(SRC,
					I18NStructuredTextUtil.getImageRefID(URLDecoder.decode(key, StandardCharsets.UTF_8)));
			}
		}
		return doc.body().html();
	}

	/**
	 * The value the client shows for the given HTML of the stored text.
	 *
	 * <p>
	 * The client puts the value into the page as HTML. A stored text can come from another source
	 * than this editor, or from a time with an older HTML safety check ({@link SafeHTML}).
	 * Therefore, the HTML that the client receives is checked again, unless the editor applies no
	 * check, see {@link #setCheckHtml(boolean)} and
	 * {@link com.top_logic.basic.html.HTMLChecker#checkDisplay(String)}. A text that the check
	 * refuses is sent as plain text: the reader sees its characters, and the browser builds no
	 * element from it. A link to an object that the reader may not discover is masked also in the
	 * plain text.
	 * </p>
	 *
	 * @see #toClientHtml(String)
	 */
	private String clientValue(String html) {
		String clientHtml = toClientHtml(html);
		if (!_checkHtml) {
			return clientHtml;
		}
		try {
			SafeHTML.getInstance().checkDisplay(clientHtml);
			return clientHtml;
		} catch (I18NException ex) {
			reportRefusal();
			return TagUtil.encodeXML(TLObjectLinkUtil.maskLinks(html, null));
		}
	}

	/**
	 * Logs that the stored text is shown as plain text, without the text.
	 */
	private void reportRefusal() {
		Object object = editedObject();
		String message = "The HTML safety check refuses the stored text of the editor '" + getID() + "'"
			+ (object == null ? "" : " for the object '" + object + "'") + ", it is shown as plain text.";
		if (_warnRefusal) {
			_warnRefusal = false;
			Logger.warn(message, ReactWysiwygControl.class);
		} else {
			Logger.debug(message, ReactWysiwygControl.class);
		}
	}

	/**
	 * The HTML the client receives for the given HTML of the stored text: masked object links, and
	 * download URLs for the images.
	 */
	private String toClientHtml(String html) {
		forgetTokensOfOtherObject();
		Map<String, Integer> occurrences = new HashMap<>();
		String masked = TLObjectLinkUtil.maskLinks(html,
			link -> maskToken(link, occurrences.merge(link, 1, Integer::sum)));
		return rewriteImageUrls(masked);
	}

	/**
	 * The token of the given occurrence of the given masked link, see {@link #_maskTokens}.
	 */
	private String maskToken(String link, int occurrence) {
		return _maskTokens.computeIfAbsent(occurrence + ":" + link, key -> newToken(link));
	}

	/**
	 * A token that names the given masked link and no other, see {@link #_maskedLinks}.
	 */
	private String newToken(String link) {
		String token = SecureRandomService.getInstance().getRandomString();
		_maskedLinks.put(token, link);
		return token;
	}

	/**
	 * Forgets the tokens of the masked links when the editor shows the text of another object than
	 * the one they were handed out for, so that a token of the former text brings in nothing.
	 *
	 * <p>
	 * An object edited in a form is compared by the persistent object behind it, so that switching
	 * between view and edit mode keeps the tokens of the text the client holds.
	 * </p>
	 *
	 * @implNote The client receives the placeholders of the new object's text with new tokens only
	 *           because the value is sent again on a switch of the object: the form
	 *           ({@code FormControl}) leaves and enters edit mode, and the field sends its value
	 *           again. The tokens of the former text are dropped here, before the text of the new
	 *           object is masked or a text of the client is taken back.
	 */
	private void forgetTokensOfOtherObject() {
		Object owner = tokenOwner();
		if (Objects.equals(owner, _tokenOwner)) {
			return;
		}
		forgetTokens();
		_tokenOwner = owner;
	}

	/**
	 * The object the tokens of the shown text are valid for, {@code null} for an editor of a value
	 * that is no attribute of an object.
	 */
	private Object tokenOwner() {
		Object owner = editedObject();
		if (owner instanceof TLObject object) {
			return TLFormObjectBase.editedObject(object);
		}
		return owner;
	}

	private void forgetTokens() {
		_maskedLinks.clear();
		_maskTokens.clear();
	}

	/**
	 * The HTML to store for the given HTML received from the client: the masked object links taken
	 * back, and image references for the download URLs.
	 *
	 * <p>
	 * The links are taken back first, so that the safety check and the image handling see the text
	 * as it is stored.
	 * </p>
	 */
	private String toStoredHtml(String clientHtml) {
		forgetTokensOfOtherObject();
		return stripImageUrls(TLObjectLinkUtil.restoreLinks(clientHtml, _maskedLinks::get));
	}

	private String extractHtml(StructuredText text) {
		if (text == null) {
			return "";
		}
		return text.getSourceCode();
	}

	/**
	 * Following an object link is offered also while the editor takes no input: a read-only editor
	 * displays the links of its content.
	 */
	@Override
	protected Set<String> scriptingDisplayCommands() {
		return Set.of(CMD_SHOW_OBJECT_LINK);
	}

	/**
	 * Displays the object an {@link TLObjectLinkUtil#TL_OBJECT object link} in the shown content
	 * points at.
	 */
	@ReactCommandHandler(value = CMD_SHOW_OBJECT_LINK,
		params = @ReactParam(name = ARG_HREF, required = true,
			description = "The link destination naming the object to display."))
	void handleShowObjectLink(ReactContext context, Map<String, Object> arguments) {
		ObjectLinks.follow(context, (String) arguments.get(ARG_HREF));
	}

	/**
	 * Asks the client to insert the given markup at the cursor of the editor.
	 *
	 * <p>
	 * The request stands until the client has carried it out and reported the text it produced,
	 * whereupon it is taken back. Requesting an insertion of markup already inserted is therefore
	 * a second insertion and not a repetition of the first.
	 * </p>
	 *
	 * <p>
	 * A link of the markup to an object that the current user may not discover is masked as in the
	 * text, and comes back as a link when the client reports the text. Its placeholder gets a fresh
	 * token, equal to no token of a link the text holds already.
	 * </p>
	 *
	 * @param html
	 *        The markup to insert.
	 */
	public void insertAtCursor(String html) {
		Map<String, Object> insert = new LinkedHashMap<>();
		insert.put(INSERT_SEQ, Integer.valueOf(++_insertions));
		forgetTokensOfOtherObject();
		insert.put(INSERT_HTML, rewriteImageUrls(TLObjectLinkUtil.maskLinks(html, this::newToken)));
		putState(INSERT, insert);
	}

	/**
	 * Applies the text the client sends and takes back what was asked of it.
	 *
	 * <p>
	 * The text is the answer to a pending {@link #INSERT} request: the markup is part of the
	 * content now, so the request is dropped - a client mounting the editor anew would otherwise
	 * carry it out a second time.
	 * </p>
	 */
	@Override
	protected void applyRawClientValue(Object rawValue) {
		// The masked links are taken back once, for the safety check and the value alike.
		String storedHtml = toStoredHtml(rawValue != null ? rawValue.toString() : "");
		if (_checkHtml) {
			ResKey problem = rawValue == null ? null : htmlProblem(storedHtml);
			setInputError(problem);
			if (problem == null) {
				applyClientText(storedHtml);
			}
		} else {
			applyClientText(storedHtml);
		}

		if (getState(INSERT) == null) {
			return;
		}
		putState(INSERT, null);
	}

	/**
	 * Applies the given text of the client, in the form it is stored, to the model.
	 */
	private void applyClientText(String storedHtml) {
		_applyingClientText = true;
		try {
			applyClientValue(toModelValue(storedHtml));
		} finally {
			_applyingClientText = false;
		}
	}

	/**
	 * The problem the application's HTML safety check ({@link SafeHTML}) finds in the given text,
	 * {@code null} if it is safe.
	 */
	private static ResKey htmlProblem(String html) {
		try {
			SafeHTML.getInstance().check(html);
			return null;
		} catch (I18NException ex) {
			return I18NConstants.ERROR_UNSAFE_HTML__PROBLEM.fill(ex.getErrorKey());
		}
	}

	/**
	 * Reports the given problem with the text received from the client on the model, so that the
	 * field shows it, or clears a reported problem.
	 */
	private void setInputError(ResKey problem) {
		FieldModel model = getFieldModel();
		if (model instanceof I18NLocalizedFieldModel localized) {
			model = localized.getDelegate();
		}
		if (model instanceof AbstractFieldModel abstractModel) {
			abstractModel.setError(problem);
		}
	}

	private String uniqueImageKey(String name) {
		if (name == null) {
			name = "image";
		}
		Map<String, BinaryData> images = _shadowCopy.getImages();
		if (!images.containsKey(name)) {
			return name;
		}
		int dot = name.lastIndexOf('.');
		String base = dot > 0 ? name.substring(0, dot) : name;
		String ext = dot > 0 ? name.substring(dot) : "";
		int counter = 1;
		String candidate;
		do {
			candidate = base + "_" + counter + ext;
			counter++;
		} while (images.containsKey(candidate));
		return candidate;
	}

}
