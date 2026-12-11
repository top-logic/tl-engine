/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view.document;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import com.top_logic.ai.core.document.DocumentFormat;
import com.top_logic.ai.core.document.DocumentPages;
import com.top_logic.ai.core.document.GeneratedDocuments;
import com.top_logic.ai.core.execution.model.DocumentKind;
import com.top_logic.ai.core.execution.model.GeneratedDocument;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.react.codeedit.CodeEditorControlProvider;
import com.top_logic.layout.react.codeedit.CodeEditorLanguage;
import com.top_logic.layout.view.ContainerElement;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.Inputs;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliques;
import com.top_logic.layout.view.command.DownloadAction;
import com.top_logic.layout.view.command.ExecuteScriptAction;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.command.LeaveEditModeAction;
import com.top_logic.layout.view.command.StoreFormStateAction;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.command.WithResult;
import com.top_logic.layout.view.command.WithResultActions;
import com.top_logic.layout.view.command.WithTransactionAction;
import com.top_logic.layout.view.element.CommandCarrierElement;
import com.top_logic.layout.view.element.FieldElement;
import com.top_logic.layout.view.element.FormElement;
import com.top_logic.layout.view.element.HtmlDisplay;
import com.top_logic.layout.view.element.HtmlElement;
import com.top_logic.layout.view.element.PanelElement;
import com.top_logic.layout.view.element.PdfElement;
import com.top_logic.layout.view.element.ReactContentSwapControl;
import com.top_logic.layout.view.element.VisibleIfElement;
import com.top_logic.layout.view.model.ChannelObjectObserver;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.dom.Expr;

/**
 * Shows the {@link GeneratedDocument} of a channel: rendered by its kind, with its exports and, in
 * edit mode, its source.
 *
 * <p>
 * Composed of the engine's own elements, built for the document on the input channel: a
 * <code>&lt;panel maximizable="true"&gt;</code> with a download command for a sole format or a
 * download menu with one entry per format ({@link GeneratedDocuments#formats(GeneratedDocument)}),
 * around a <code>&lt;form&gt;</code> that shows the rendering
 * ({@link GeneratedDocuments#view(GeneratedDocument)}) in an <code>&lt;html display="document"&gt;</code>
 * and, in edit mode, the <code>&lt;field&gt;</code> of the source. A document whose stored file is a
 * PDF shows it in a <code>&lt;pdf&gt;</code> viewer instead. The form saves the source through
 * {@link WriteSourceAction}, i.e. through {@link GeneratedDocuments#writeSource(GeneratedDocument, String)};
 * {@link SourceWritableRule} decides whether it offers to edit.
 * </p>
 *
 * <p>
 * Rendering and file stand on channels of the control, which it writes again whenever the document
 * changes, also by another transaction (an agent editing the text). The composition is built anew
 * only when another document, or a document of another kind or file format, is shown, since the
 * formats - and so the commands - depend on them. While the channel holds no document, the control
 * shows nothing.
 * </p>
 */
public class DocumentViewControl extends ReactContentSwapControl {

	/** The local channel holding the document, as the commands and the form read it. */
	static final String DOCUMENT = "document";

	/** The local channel holding the rendering of the document, an HTML page. */
	static final String VIEW = "documentView";

	/** The local channel holding whether the form is in edit mode. */
	static final String EDIT = "documentEdit";

	/** The local channel holding the file stored with the document. */
	static final String FILE = "documentFile";

	/**
	 * The clique of the download commands of a document with several formats, configured in this
	 * module as a menu with the download icon.
	 */
	static final String DOWNLOAD_CLIQUE = "download";

	/** The icon of the download commands of the React view layer. */
	private static final ThemeImage DOWNLOAD_ICON = ThemeImage.icon("css:bi bi-download");

	private final ViewChannel _input;

	private final ViewChannel _view = new DefaultViewChannel(VIEW);

	private final ViewChannel _edit = new DefaultViewChannel(EDIT);

	private final ViewChannel _file = new DefaultViewChannel(FILE);

	private GeneratedDocument _shown;

	private String _shownKind;

	/**
	 * Creates a {@link DocumentViewControl}.
	 *
	 * @param context
	 *        The context of the view.
	 * @param input
	 *        The channel holding the document.
	 */
	public DocumentViewControl(ViewContext context, ViewChannel input) {
		super(context);
		_input = input;

		Registration registration = input.addListener((sender, oldValue, newValue) -> update());
		addCleanupAction(registration::dispose);

		ChannelObjectObserver observer = new ChannelObjectObserver(List.of(input), Set.of(), this::update);
		addAttachListener(() -> observer.attach(context.getModelScope()));
		addDetachListener(observer::detach);

		update();
	}

	/**
	 * Shows what the input channel holds now.
	 */
	private void update() {
		GeneratedDocument document = document(_input.get());
		if (document == null) {
			_shown = null;
			_shownKind = null;
			if (hasContent()) {
				showContent(List.of(), getViewContext(), null);
			}
			return;
		}
		BinaryData file = GeneratedDocuments.file(document);
		String kind = GeneratedDocuments.kindName(document)
			+ (file == null ? "" : ":" + DocumentFormat.ofFile(file).name());
		_file.set(file);
		_view.set(isPdf(file) ? null : render(document));
		if (document != _shown || !Objects.equals(kind, _shownKind)) {
			_shown = document;
			_shownKind = kind;
			build(document, isPdf(file));
		}
	}

	private static GeneratedDocument document(Object value) {
		Collection<?> objects = ChannelObjectObserver.objects(value);
		if (objects.size() != 1) {
			return null;
		}
		Object object = objects.iterator().next();
		return object instanceof GeneratedDocument document && document.tValid() ? document : null;
	}

	/**
	 * The rendering of the document; a page naming the problem where the document cannot be
	 * rendered.
	 */
	private static String render(GeneratedDocument document) {
		try {
			return GeneratedDocuments.view(document);
		} catch (RuntimeException ex) {
			Logger.info("Cannot render document " + document + ": " + ex.getMessage(), ex, DocumentViewControl.class);
			String message = String.valueOf(ex.getMessage()).replace("&", "&amp;").replace("<", "&lt;");
			return DocumentPages.page(document.getTitle(), "<p>" + message + "</p>");
		}
	}

	private static boolean isPdf(BinaryData file) {
		return file != null && DocumentFormat.PDF.name().equals(DocumentFormat.ofFile(file).name());
	}

	private void build(GeneratedDocument document, boolean pdf) {
		ViewContext context = getViewContext()
			.withLocalChannel(DOCUMENT, _input)
			.withLocalChannel(VIEW, _view)
			.withLocalChannel(EDIT, _edit)
			.withLocalChannel(FILE, _file);

		List<DocumentFormat> formats = GeneratedDocuments.formats(document);
		List<ViewCommand.Config> commands = new ArrayList<>();
		if (formats.size() == 1) {
			DocumentFormat format = formats.get(0);
			commands.add(export(format, I18NConstants.DOWNLOAD__FORMAT.fill(format.label()), DOWNLOAD_ICON,
				CommandCliques.EXPORT));
		} else {
			for (DocumentFormat format : formats) {
				commands.add(export(format, format.label(),
					ThemeImage.icon("css:bi bi-filetype-" + format.name()), DOWNLOAD_CLIQUE));
			}
		}

		PanelElement.Config panel = TypedConfiguration.newConfigItem(PanelElement.Config.class);
		set(panel, PanelElement.Config.MAXIMIZABLE, Boolean.TRUE);
		set(panel, PanelElement.Config.FILL, Boolean.TRUE);
		set(panel, CommandCarrierElement.Config.COMMANDS, commands);
		set(panel, ContainerElement.Config.CHILDREN, List.of(form(document, pdf)));

		// Not the simple context: the transaction of the save chain looks up its action scope in it.
		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(DocumentViewControl.class);
		UIElement element = instantiation.getInstance(panel);
		try {
			instantiation.checkErrors();
		} catch (ConfigurationException ex) {
			throw new IllegalStateException("The document view's own composition is invalid.", ex);
		}
		showContent(List.of(element), context, null);
	}

	/**
	 * The command downloading the document as a file of the given format.
	 *
	 * <p>
	 * A sole format is one button that says the action and the format. Several formats are the
	 * entries of the menu of the clique {@link #DOWNLOAD_CLIQUE}, which carries the download icon
	 * and the label: an entry then only names its format.
	 * </p>
	 */
	private static GenericViewCommand.Config export(DocumentFormat format, ResKey label, ThemeImage image,
			String clique) {
		ExecuteScriptAction.Config script = TypedConfiguration.newConfigItem(ExecuteScriptAction.Config.class);
		set(script, ExecuteScriptAction.Config.FUNCTION,
			expr(ExecuteScriptAction.Config.FUNCTION, "aiDocumentExport($" + DOCUMENT + ", '" + format.name() + "')"));
		WithResult withResult = TypedConfiguration.newConfigItem(WithResult.class);
		List<PolymorphicConfiguration<?>> followUps = List.of(TypedConfiguration.newConfigItem(DownloadAction.Config.class));
		set(withResult, WithResult.ACTIONS, followUps);
		set(script, WithResultActions.WITH_RESULT, withResult);

		GenericViewCommand.Config command = TypedConfiguration.newConfigItem(GenericViewCommand.Config.class);
		set(command, ViewCommand.Config.NAME, "export-" + format.name());
		set(command, ViewCommand.Config.LABEL, label);
		set(command, ViewCommand.Config.IMAGE, image);
		set(command, ViewCommand.Config.CLIQUE, clique);
		set(command, Inputs.INPUTS, List.of(new InputRef(new ChannelRef(DOCUMENT))));
		List<PolymorphicConfiguration<?>> actions = List.of(script);
		set(command, "actions", actions);
		return command;
	}

	/**
	 * The form around the rendering, which edits the source in its edit mode.
	 *
	 * @param pdf
	 *        Whether the document is shown as the PDF file it stores rather than as a page.
	 */
	private static FormElement.Config form(GeneratedDocument document, boolean pdf) {
		UIElement.Config display;
		if (pdf) {
			PdfElement.Config viewer = TypedConfiguration.newConfigItem(PdfElement.Config.class);
			set(viewer, PdfElement.Config.INPUT, new ChannelRef(FILE));
			display = viewer;
		} else {
			HtmlElement.Config html = TypedConfiguration.newConfigItem(HtmlElement.Config.class);
			set(html, HtmlElement.Config.INPUT, new ChannelRef(VIEW));
			set(html, HtmlElement.Config.DISPLAY, HtmlDisplay.DOCUMENT);
			display = html;
		}

		CodeEditorControlProvider.Config<?> editor =
			TypedConfiguration.newConfigItem(CodeEditorControlProvider.Config.class);
		set(editor, CodeEditorControlProvider.Config.LANGUAGE,
			DocumentKind.HTML_CLASSIFIER.equals(GeneratedDocuments.kindName(document)) ? CodeEditorLanguage.HTML
				: CodeEditorLanguage.MARKDOWN);
		FieldElement.Config field = TypedConfiguration.newConfigItem(FieldElement.Config.class);
		set(field, FieldElement.Config.ATTRIBUTE, GeneratedDocument.SOURCE_ATTR);
		set(field, FieldElement.Config.FULL_LINE, Boolean.TRUE);
		set(field, FieldElement.Config.INPUT_CONTROL, editor);

		FormElement.Config form = TypedConfiguration.newConfigItem(FormElement.Config.class);
		set(form, FormElement.Config.INPUT, new ChannelRef(DOCUMENT));
		set(form, FormElement.Config.EDIT_MODE, new ChannelRef(EDIT));
		set(form, FormElement.Config.EDIT_EXECUTABILITY,
			List.of(TypedConfiguration.newConfigItem(SourceWritableRule.Config.class)));
		set(form, FormElement.Config.SAVE_ACTIONS, saveActions());
		set(form, ContainerElement.Config.CHILDREN, List.of(
			visibleIf("!$" + EDIT, display),
			visibleIf("$" + EDIT, field)));
		return form;
	}

	/**
	 * Stores the edited source and writes it through
	 * {@link GeneratedDocuments#writeSource(GeneratedDocument, String)}, in one transaction, then
	 * leaves the edit mode.
	 */
	private static List<PolymorphicConfiguration<?>> saveActions() {
		WithTransactionAction.Config transaction = TypedConfiguration.newConfigItem(WithTransactionAction.Config.class);
		List<PolymorphicConfiguration<?>> inner = List.of(
			TypedConfiguration.newConfigItem(StoreFormStateAction.Config.class),
			TypedConfiguration.newConfigItem(WriteSourceAction.Config.class));
		set(transaction, WithTransactionAction.Config.ACTIONS, inner);
		return List.of(transaction, TypedConfiguration.newConfigItem(LeaveEditModeAction.Config.class));
	}

	private static VisibleIfElement.Config visibleIf(String condition, UIElement.Config content) {
		VisibleIfElement.Config config = TypedConfiguration.newConfigItem(VisibleIfElement.Config.class);
		set(config, VisibleIfElement.Config.INPUT, new InputRef(new ChannelRef(EDIT)));
		set(config, VisibleIfElement.Config.EXPR, expr(VisibleIfElement.Config.EXPR, condition));
		set(config, VisibleIfElement.Config.CONTENT, List.of(content));
		return config;
	}

	private static Expr expr(String property, String source) {
		try {
			return ExprFormat.INSTANCE.getValue(property, source);
		} catch (ConfigurationException ex) {
			throw new IllegalStateException("The document view's own expression does not parse: " + source, ex);
		}
	}

	private static void set(ConfigurationItem item, String property, Object value) {
		item.update(item.descriptor().getProperty(property), value);
	}

}
