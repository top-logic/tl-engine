/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.wysiwyg;

import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.Test;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.TestUtils;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;
import test.com.top_logic.layout.react.wysiwyg.TestHtmlConfigProvider.HtmlConfig;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.format.configured.FormatterService;
import com.top_logic.basic.html.SafeHTML;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.html.i18n.DefaultHtmlResKey;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.configedit.ConfigControlService;
import com.top_logic.layout.configedit.ConfigFieldModel;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ForwardingReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactRenderedTextControl;
import com.top_logic.layout.react.control.html.ReactHtmlControl;
import com.top_logic.layout.react.navigation.ObjectNavigator;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.wysiwyg.ReactWysiwygControl;
import com.top_logic.layout.react.wysiwyg.WysiwygControlProvider;
import com.top_logic.layout.view.form.AttributeFieldModel;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.layout.wysiwyg.ui.StructuredText;
import com.top_logic.layout.wysiwyg.ui.StructuredTextPDFRenderer;
import com.top_logic.layout.wysiwyg.ui.TLObjectLinkUtil;
import com.top_logic.layout.wysiwyg.ui.excel.StructuredTextExcelHandler;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.parser.ParseException;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.Column;
import com.top_logic.table.FilterState;
import com.top_logic.table.filter.TextFilterState;
import com.top_logic.tool.boundsec.commandhandlers.BookmarkService;
import com.top_logic.tool.boundsec.manager.AccessManager;

/**
 * Tests that an object link in a formatted text follows the rule for a masked element: a reader who
 * may not discover the linked object receives a placeholder, and no label, no link and no identity
 * of the object, from the editor as from the outputs derived from the text. Saving the text keeps
 * each hidden link that the reader did not delete, and keeps a link that the client sends only if
 * the reader may discover its object. Following a link to such an object leads nowhere.
 *
 * <p>
 * The test model {@value #MODULE} and its access rights are installed from the configuration next
 * to this class: a topic may be read, and thereby discovered, by its reader only. The
 * {@link #_reader} is reader of {@link #_shown}, but not of {@link #_hidden}.
 * </p>
 *
 * @see ReactWysiwygControl
 */
@SuppressWarnings("javadoc")
public class TestMaskedObjectLinks extends AbstractSearchExpressionTest {

	/** Name of the test model module. */
	private static final String MODULE = "TestMaskedObjectLinks";

	/** Qualified name of the test type. */
	private static final String TOPIC = MODULE + ":Topic";

	/** Name of the reference to the person holding the reader role on a topic. */
	private static final String READER = "reader";

	/** Name of the formatted text of a topic. */
	private static final String TEXT = "text";

	/** The state asking the client to insert markup at the cursor. */
	private static final String INSERT = "insert";

	/** Field of {@link #INSERT} holding the markup to insert. */
	private static final String INSERT_HTML = "html";

	/** The command the client sends when the user follows an object link. */
	private static final String CMD_SHOW_OBJECT_LINK = "showObjectLink";

	/** The {@link #CMD_SHOW_OBJECT_LINK} argument naming the object to display. */
	private static final String ARG_HREF = "href";

	/** The label of {@link #_hidden}, which the stored text gives the link to it. */
	private static final String HIDDEN_LABEL = "hiddenTopic";

	/** The label of {@link #_shown}, which the stored text gives the link to it. */
	private static final String SHOWN_LABEL = "shownTopic";

	/**
	 * Name of the untyped configuration file next to this class; the typed configuration file
	 * installing the test model and its access rights is derived from it.
	 */
	private static final String CONFIG_FILE = "TestMaskedObjectLinks.xml";

	/** The trigger character a mention stores in the chip it inserts. */
	private static final String MENTION_TRIGGER = "@";

	/** The command the client sends when the text of the editor changed. */
	private static final String CMD_VALUE_CHANGED = ReactFormFieldControl.CMD_VALUE_CHANGED;

	/** The {@link #CMD_VALUE_CHANGED} argument holding the text. */
	private static final String ARG_VALUE = "value";

	/** A link destination naming an object that does not exist. */
	private static final String GONE_HREF = "?id=987654321&branch=1&type=GenericObject";

	/** The label of the link to {@link #GONE_HREF}. */
	private static final String GONE_LABEL = "goneTopic";

	/** A placeholder of a masked object link in the text of the client. */
	private static final Pattern PLACEHOLDER = Pattern.compile("<span data-masked=\"([^\"]*)\">[^<]*</span>");

	/** May discover {@link #_shown}, but not {@link #_hidden}. */
	private Person _reader;

	/** A topic {@link #_reader} may discover. */
	private TLObject _shown;

	/** A topic {@link #_reader} may not discover. */
	private TLObject _hidden;

	private Targets _navigator;

	private Messages _messages;

	private ReactContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_reader = TestPerson.createPerson("maskedLinksReader");
		_shown = newObject(TOPIC, SHOWN_LABEL);
		_hidden = newObject(TOPIC, HIDDEN_LABEL);
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_shown.tUpdateByName(READER, _reader);
			tx.commit();
		}

		_navigator = new Targets();
		_messages = new Messages();
		_context = new ForwardingReactContext(new DefaultReactContext("", "test", new SSEUpdateQueue(),
			new ReactWindowRegistry("test"))) {
			@Override
			public ObjectNavigator getObjectNavigator() {
				return _navigator;
			}

			@Override
			public ErrorSink getErrorSink() {
				return _messages;
			}
		};
	}

	@Override
	protected void tearDown() throws Exception {
		_context = null;
		_messages = null;
		_navigator = null;
		// Deletes the topics.
		super.tearDown();
		TestPerson.deletePersonAndUser(_reader);
		_reader = null;
		_shown = null;
		_hidden = null;
	}

	@Override
	protected boolean checksSecurity() {
		return true;
	}

	/**
	 * The read-only display of a text sends no label and no identity of a linked object the reader
	 * may not discover, but a placeholder in its place.
	 */
	public void testDisplayMasksUndiscoverableLink() {
		becomeUser(_reader);
		ReactWysiwygControl display = control(field(textWith(link(_hidden, HIDDEN_LABEL)), false));

		assertMasked(display.stateAsJSON(), _hidden, HIDDEN_LABEL);
	}

	/**
	 * The HTML parser reads a CDATA section as a comment up to the first closing angle bracket, so
	 * the start tag of a link in it lands in a comment and its label in the following text. The
	 * label is masked as well, up to the end tag of the link.
	 */
	public void testLabelOfLinkDividedByCdataSectionIsMasked() {
		becomeUser(_reader);
		String text = "<p><![CDATA[x" + link(_hidden, HIDDEN_LABEL) + "]]> for details.</p>";
		ReactWysiwygControl display = control(field(new StructuredText(text), false));

		String value = clientValue(display);
		assertMasked(value, _hidden, HIDDEN_LABEL);
		assertTrue(value, value.contains("for details."));
	}

	/**
	 * The label of a link divided by a CDATA section is masked also where no end tag of the link
	 * follows it.
	 */
	public void testLabelOfDividedLinkWithoutEndTagIsMasked() {
		becomeUser(_reader);
		String text = "<p><![CDATA[x" + link(_hidden, HIDDEN_LABEL).replace("</a>", "") + "]]></p>";
		ReactWysiwygControl display = control(field(new StructuredText(text), false));

		assertMasked(clientValue(display), _hidden, HIDDEN_LABEL);
	}

	/**
	 * The label of a link divided by a CDATA section can stand in the value of an attribute of an
	 * element that follows: it is masked as well.
	 */
	public void testLabelInAttributeAfterDividedLinkIsMasked() {
		becomeUser(_reader);
		String startTag = link(_hidden, "").replace("</a>", "");
		String text = "<p><![CDATA[x" + startTag + "]]><span title=\"" + HIDDEN_LABEL + "\">x</span></a> for details.</p>";
		ReactWysiwygControl display = control(field(new StructuredText(text), false));

		String value = clientValue(display);
		assertMasked(value, _hidden, HIDDEN_LABEL);
		assertTrue(value, value.contains("for details."));
	}

	/**
	 * The outputs derived from a text mask the label of a link divided by a CDATA section, as the
	 * display does: the first line, the label and the Excel export.
	 */
	public void testDerivedOutputsMaskLabelOfDividedLink() throws IOException {
		becomeUser(_reader);
		StructuredText text = new StructuredText("<p><![CDATA[x" + link(_hidden, HIDDEN_LABEL) + "]]> for details.</p>");

		String preview = WysiwygControlProvider.htmlPreview(text);
		assertFalse(preview, preview.contains(HIDDEN_LABEL));
		assertTrue(preview, preview.contains("for details."));

		String label = MetaLabelProvider.INSTANCE.getLabel(text);
		assertFalse(label, label.contains(HIDDEN_LABEL));
		assertTrue(label, label.contains("for details."));

		try (XSSFWorkbook workbook = new XSSFWorkbook()) {
			Cell cell = workbook.createSheet("Data").createRow(0).createCell(0);
			new StructuredTextExcelHandler().setValue(cell, workbook, text, null);

			String exported = cell.getRichStringCellValue().getString();
			assertFalse(exported, exported.contains(HIDDEN_LABEL));
			assertTrue(exported, exported.contains("for details."));
		}
	}

	/**
	 * Escaped link markup whose class is written with a character reference, escaped as well: the
	 * client shows the reference, and the characters read as HTML give an object link. It is
	 * masked as well.
	 */
	public void testEscapedLinkMarkupWithEncodedClassIsMasked() {
		becomeUser(_reader);
		String escaped =
			encodedClassLink(_hidden, HIDDEN_LABEL).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
		ReactWysiwygControl display = control(field(textWith(escaped), false));

		assertMasked(clientValue(display), _hidden, HIDDEN_LABEL);
	}

	/**
	 * The parser reads the character <code>&lt;</code> before a character reference as text, and
	 * the reference gives the letter: the text holds the start tag of a link. It is masked, also in
	 * the value of an attribute.
	 */
	public void testStartTagWithReferenceAfterLessThanIsMasked() {
		for (String start : List.of("<&#97;", "<&#65;", "<&#x61;", "<&#X41;", "<&#097;", "<&#97")) {
			assertSpellingMasked(start, "<p>See " + start + " class=\"tlObject\" href=\"" + href(_hidden) + "\">"
				+ HIDDEN_LABEL + "</a> for details.</p>");
		}
		assertSpellingMasked("attribute", "<p><span title='<&#x61; class=\"tlObject\" href=\"" + href(_hidden) + "\">"
			+ HIDDEN_LABEL + "</a>'>See</span> for details.</p>");
	}

	/**
	 * The parser decodes a bare <code>&amp;</code> and the reference <code>&amp;num;</code> to the
	 * characters <code>&amp;#</code>, which read as HTML give a letter of the class: the escaped
	 * markup is the markup of an object link. It is masked.
	 */
	public void testClassWithReferenceOfNumberSignIsMasked() {
		for (String className : List.of("tl&&num;79;bject", "tl&&num;x4f;bject", "tl&&num;79bject")) {
			assertSpellingMasked(className, escapedLinkWithClass(className));
		}
	}

	/**
	 * Each spelling of the start of a link that the parser decodes to <code>&lt;a</code> is masked:
	 * named and numeric references, in upper and lower case, with and without leading zeros and
	 * semicolon.
	 */
	public void testEachSpellingOfStartTagIsMasked() {
		for (String start : List.of("&lt;a", "&LT;a", "&lta", "&LTa", "&lt;A", "&#60;a", "&#060;a", "&#60a",
			"&#x3c;a", "&#X3C;a", "&#x003C;a", "&lt;&#97;")) {
			assertSpellingMasked(start, "<p>See " + start + " class=\"tlObject\" href=\"" + href(_hidden) + "\">"
				+ HIDDEN_LABEL + "</a> for details.</p>");
		}
	}

	/**
	 * Each spelling of the class of a link in escaped markup that, read as HTML, gives the class
	 * {@link TLObjectLinkUtil#TL_OBJECT} is masked.
	 */
	public void testEachSpellingOfClassIsMasked() {
		for (String className : List.of("TLOBJECT", "tl&#79;bject", "tl&#x4f;bject", "tl&amp;#79;bject",
			"tl&amp#79;bject", "tl&AMP;#79;bject", "tl&AMP#79;bject", "tl&#38;#79;bject", "tl&&#35;79;bject",
			"tl&#x26;#x4F;bject")) {
			assertSpellingMasked(className, escapedLinkWithClass(className));
		}
	}

	/**
	 * A start tag of a hidden link in a comment between two paragraphs, without end tag: its label
	 * ends at the start of the next paragraph, so the text and the image of the following
	 * paragraphs stay.
	 */
	public void testLabelAfterStartTagAtTopLevelEndsAtNextBlock() {
		becomeUser(_reader);
		String text = "<p>Intro</p><!--" + link(_hidden, "").replace("</a>", "") + "-->" + HIDDEN_LABEL
			+ "<p>Report text <img src=\"data:image/png;base64,AAAA\" alt=\"chart\"></p><p>Conclusion</p>";
		ReactWysiwygControl display = control(field(new StructuredText(text), false));

		String value = clientValue(display);
		assertFalse(value, value.contains(HIDDEN_LABEL));
		assertFalse(value, value.contains(idArgument(_hidden)));
		assertTrue(value, value.contains("Report text"));
		assertTrue(value, value.contains("data:image/png;base64,AAAA"));
		assertTrue(value, value.contains("chart"));
		assertTrue(value, value.contains("Conclusion"));
	}

	/**
	 * Asserts that the read-only display of the given text masks the link to {@link #_hidden} that
	 * the text holds in the given spelling.
	 */
	private void assertSpellingMasked(String spelling, String text) {
		becomeUser(_reader);
		ReactWysiwygControl display = control(field(new StructuredText(text), false));

		String value = clientValue(display);
		assertFalse("Spelling " + spelling + ": the client receives the label: " + value, value.contains(HIDDEN_LABEL));
		assertFalse("Spelling " + spelling + ": the client receives the identity: " + value,
			value.contains(idArgument(_hidden)));
	}

	/**
	 * Escaped markup of a link to {@link #_hidden} with the given class, and with a bare
	 * <code>&amp;</code> in its destination, as a writer can type it.
	 */
	private String escapedLinkWithClass(String className) {
		return "<p>See &lt;a class=\"" + className + "\" href=\"" + href(_hidden) + "\"&gt;" + HIDDEN_LABEL
			+ "&lt;/a&gt; for details.</p>";
	}

	/**
	 * A text that the HTML check refuses is sent as plain text: its characters, with the markup of
	 * a link in a CDATA section, are masked as well.
	 */
	public void testRefusedTextMasksLinkInCdataSection() {
		becomeUser(_reader);
		// The browser reads an element with an event attribute from this text.
		String refused = "<p><!--><img src=\"x\" onerror=\"window.tlProbe=1\">--></p>";
		String text = refused + "<p>See <![CDATA[" + link(_hidden, HIDDEN_LABEL) + "]]> for details.</p>";
		ReactWysiwygControl display = control(field(new StructuredText(text), false));

		String value = clientValue(display);
		assertTrue("The text is not sent as plain text: " + value, value.contains("&lt;![CDATA["));
		assertMasked(value, _hidden, HIDDEN_LABEL);
	}

	/**
	 * The editor of a text sends no label and no identity of a linked object the reader may not
	 * discover, but a placeholder in its place.
	 */
	public void testEditorMasksUndiscoverableLink() {
		becomeUser(_reader);
		ReactWysiwygControl editor = control(field(textWith(link(_hidden, HIDDEN_LABEL)), true));

		assertMasked(editor.stateAsJSON(), _hidden, HIDDEN_LABEL);
	}

	/**
	 * A link whose class is written with a character reference is an object link for the parser
	 * and the browser: the editor and the label of the text mask it like any other.
	 */
	public void testLinkWithEncodedClassIsMasked() {
		becomeUser(_reader);
		String link = encodedClassLink(_hidden, HIDDEN_LABEL);
		ReactWysiwygControl editor = control(field(textWith(link), true));

		assertMasked(editor.stateAsJSON(), _hidden, HIDDEN_LABEL);
		assertEquals("See " + MaskedValues.placeholder() + " for details.",
			MetaLabelProvider.INSTANCE.getLabel(textWith(link)));
	}

	/**
	 * A mention, stored as a chip, of an object the reader may not discover is masked like any
	 * other object link.
	 */
	public void testMentionOfUndiscoverableObjectIsMasked() {
		becomeUser(_reader);
		ReactWysiwygControl editor = control(field(textWith(mention(_hidden, HIDDEN_LABEL)), true));

		assertMasked(editor.stateAsJSON(), _hidden, HIDDEN_LABEL);
	}

	/**
	 * A text that reaches a displayed control later, as an update of the value, is masked as well:
	 * the update sends the state the control holds then.
	 */
	public void testUpdatedTextMasksUndiscoverableLink() {
		becomeUser(_reader);
		AbstractFieldModel field = field(textWith(link(_shown, SHOWN_LABEL)), false);
		ReactWysiwygControl display = control(field);

		field.setValue(textWith(link(_hidden, HIDDEN_LABEL)));

		assertMasked(display.stateAsJSON(), _hidden, HIDDEN_LABEL);
	}

	/**
	 * A linked object the reader may discover is sent as before, with its label and its link.
	 */
	public void testDiscoverableLinkIsShown() {
		becomeUser(_reader);
		ReactWysiwygControl display = control(field(textWith(link(_shown, SHOWN_LABEL)), false));

		String html = (String) display.scriptingScalarState().get(FieldState.VALUE__PROP);
		assertTrue(html, html.contains(">" + SHOWN_LABEL + "<"));
		assertTrue(html, html.contains(idArgument(_shown)));
	}

	/**
	 * Following a link to an object the reader may not discover leads nowhere, and is answered as
	 * for a link to an unknown object: a crafted link must not tell whether the object exists or
	 * where it is displayed.
	 */
	public void testFollowingLinkToUndiscoverableObjectLeadsNowhere() {
		becomeUser(_reader);
		ReactWysiwygControl display = control(field(textWith(link(_hidden, HIDDEN_LABEL)), false));

		display.executeCommand(CMD_SHOW_OBJECT_LINK, Map.of(ARG_HREF, href(_hidden)));

		assertEquals("The view of an object the reader may not discover is not opened.",
			List.of(), _navigator.shown());
		assertEquals(1, _messages.errors().size());
	}

	/**
	 * Following a link to an object the reader may discover displays it.
	 */
	public void testFollowingLinkToDiscoverableObjectShowsIt() {
		becomeUser(_reader);
		ReactWysiwygControl display = control(field(textWith(link(_shown, SHOWN_LABEL)), false));

		display.executeCommand(CMD_SHOW_OBJECT_LINK, Map.of(ARG_HREF, href(_shown)));

		assertEquals(List.of(_shown), _navigator.shown());
		assertEquals(List.of(), _messages.errors());
	}

	/**
	 * A link to an object the reader may not discover gets the same answer as a link to an object
	 * that does not exist.
	 */
	public void testFollowingHiddenAndUnknownLinkGiveTheSameAnswer() throws IOException {
		becomeUser(_reader);
		ReactWysiwygControl display = control(field(textWith(link(_hidden, HIDDEN_LABEL)), false));

		display.executeCommand(CMD_SHOW_OBJECT_LINK, Map.of(ARG_HREF, href(_hidden)));
		display.executeCommand(CMD_SHOW_OBJECT_LINK, Map.of(ARG_HREF, GONE_HREF));

		assertEquals(2, _messages.errors().size());
		assertEquals(text(_messages.errors().get(1)), text(_messages.errors().get(0)));
	}

	/**
	 * A link whose destination names no existing object is masked as well, also for a user who
	 * may discover every object.
	 */
	public void testLinkToNoObjectIsMasked() {
		becomeUser(PersonManager.getManager().getRoot());
		ReactWysiwygControl display = control(field(textWith(anchor(GONE_HREF, GONE_LABEL)), false));

		String html = clientValue(display);
		assertFalse(html, html.contains(GONE_LABEL));
		assertTrue(html, html.contains(MaskedValues.placeholder()));
	}

	/**
	 * A user who may discover every object receives the hidden link as it is stored.
	 */
	public void testLinkShownToUserWhoMayDiscoverIt() {
		becomeUser(PersonManager.getManager().getRoot());
		ReactWysiwygControl display = control(field(textWith(link(_hidden, HIDDEN_LABEL)), false));

		assertTrue(clientValue(display).contains(">" + HIDDEN_LABEL + "<"));
	}

	/**
	 * Saving the text as the client received it, with an edit beside the placeholder, stores the
	 * hidden link unchanged.
	 */
	public void testSaveKeepsMaskedLink() {
		becomeUser(_reader);
		String link = link(_hidden, HIDDEN_LABEL);
		AbstractFieldModel field = field(textWith(link), true);
		ReactWysiwygControl editor = control(field);

		send(editor, clientValue(editor).replace("for details", "for all details"));

		assertEquals("<p>See " + link + " for all details.</p>", storedSource(field));
	}

	/**
	 * A link that the client writes by hand to an object the writer may not discover is not saved:
	 * its text stays as plain text.
	 */
	public void testSaveDropsNewLinkToUndiscoverableObject() {
		becomeUser(_reader);
		AbstractFieldModel field = field(new StructuredText("<p>Text</p>"), true);
		ReactWysiwygControl editor = control(field);

		send(editor, "<p>Text " + link(_hidden, "forged") + "</p>");

		assertEquals("<p>Text forged</p>", storedSource(field));
	}

	/**
	 * A link that the client writes by hand to an identity without an object is not saved: its text
	 * stays as plain text.
	 */
	public void testSaveDropsNewLinkToNoObject() {
		becomeUser(_reader);
		AbstractFieldModel field = field(new StructuredText("<p>Text</p>"), true);
		ReactWysiwygControl editor = control(field);

		send(editor, "<p>Text " + anchor(GONE_HREF, GONE_LABEL) + "</p>");

		assertEquals("<p>Text " + GONE_LABEL + "</p>", storedSource(field));
	}

	/**
	 * A new link to an object the writer may discover is saved as the client wrote it, a mention
	 * from the list as well as a link with a label of the writer's own.
	 */
	public void testSaveKeepsNewLinkToDiscoverableObject() {
		becomeUser(_reader);
		AbstractFieldModel field = field(new StructuredText("<p>Text</p>"), true);
		ReactWysiwygControl editor = control(field);
		String text = "<p>Text " + mention(_shown, SHOWN_LABEL) + " and " + link(_shown, "other label") + "</p>";

		send(editor, text);

		assertEquals(text, storedSource(field));
	}

	/**
	 * The stored text gives no exemption: a link to an object the writer may not discover is not
	 * saved where the client sends it as a link, also where the stored text holds it. Otherwise a
	 * guessed link would tell which object a placeholder stands for.
	 */
	public void testSaveDropsLinkOfStoredTextSentAsLink() {
		becomeUser(_reader);
		StructuredText stored = textWith(link(_hidden, HIDDEN_LABEL));
		AbstractFieldModel field = field(stored, true);
		ReactWysiwygControl editor = control(field);

		send(editor, stored.getSourceCode().replace("for details", "for all details"));

		assertEquals("<p>See " + HIDDEN_LABEL + " for all details.</p>", storedSource(field));
	}

	/**
	 * A link whose CSS class the client writes with a character reference is checked as well: the
	 * client takes it as an object link.
	 */
	public void testSaveDropsLinkWithEncodedClass() {
		becomeUser(_reader);
		AbstractFieldModel field = field(new StructuredText("<p>Text</p>"), true);
		ReactWysiwygControl editor = control(field);

		send(editor, "<p>Text " + link(_hidden, "forged").replace("tlObject", "tl&#79;bject") + "</p>");

		assertEquals("<p>Text forged</p>", storedSource(field));
	}

	/**
	 * A link that is not saved is removed together with its wrapper, which holds the icon of the
	 * object's type; its label stays.
	 */
	public void testSaveDropsWrapperOfDroppedLink() {
		becomeUser(_reader);
		AbstractFieldModel field = field(new StructuredText("<p>Text</p>"), true);
		ReactWysiwygControl editor = control(field);
		String wrapper = "<span class=\"" + TLObjectLinkUtil.TL_OBJECT_WRAPPER + "\"><img src=\"/type-icon.png\">&nbsp;"
			+ link(_hidden, "forged") + "</span>";

		send(editor, "<p>Text " + wrapper + "</p>");

		assertEquals("<p>Text forged</p>", storedSource(field));
	}

	/**
	 * Only the type icon of the wrapper of a link that is not saved is removed: the other content of
	 * the wrapper stays, also a placeholder, which gets back its link.
	 */
	public void testSaveKeepsOtherContentOfWrapperOfDroppedLink() {
		becomeUser(_reader);
		String link = link(_hidden, HIDDEN_LABEL);
		AbstractFieldModel field = field(textWith(link), true);
		ReactWysiwygControl editor = control(field);
		String placeholder = placeholders(clientValue(editor)).get(0);
		String wrapper = "<span class=\"" + TLObjectLinkUtil.TL_OBJECT_WRAPPER + "\"><img src=\"/type-icon.png\">&nbsp;"
			+ anchor(GONE_HREF, "a") + " and " + placeholder + "</span>";

		send(editor, "<p>See " + wrapper + " for details.</p>");

		assertEquals("<p>See a and " + link + " for details.</p>", storedSource(field));
	}

	/**
	 * The content of a link that is not saved stays in its place, so that a placeholder in it gets
	 * back its link.
	 */
	public void testSaveKeepsPlaceholderInDroppedLink() {
		becomeUser(_reader);
		String link = link(_hidden, HIDDEN_LABEL);
		AbstractFieldModel field = field(textWith(link), true);
		ReactWysiwygControl editor = control(field);
		String placeholder = placeholders(clientValue(editor)).get(0);

		send(editor, "<p>See " + anchor(GONE_HREF, "x " + placeholder) + " for details.</p>");

		assertEquals("<p>See x " + link + " for details.</p>", storedSource(field));
	}

	/**
	 * A new link that is saved gets the destination that the engine writes for its object, without
	 * the host and the query of the client.
	 */
	public void testSaveGivesNewLinkTheDestinationOfItsObject() {
		becomeUser(_reader);
		AbstractFieldModel field = field(new StructuredText("<p>Text</p>"), true);
		ReactWysiwygControl editor = control(field);

		send(editor, "<p>Text " + anchor("https://host.invalid/app/" + href(_shown) + "&section=s1", "label") + "</p>");

		assertEquals("<p>Text " + link(_shown, "label") + "</p>", storedSource(field));
	}

	/**
	 * Deleting the placeholder deletes the hidden link.
	 */
	public void testDeletedPlaceholderDeletesLink() {
		becomeUser(_reader);
		AbstractFieldModel field = field(textWith(link(_hidden, HIDDEN_LABEL)), true);
		ReactWysiwygControl editor = control(field);

		send(editor, PLACEHOLDER.matcher(clientValue(editor)).replaceAll(""));

		assertEquals("<p>See  for details.</p>", storedSource(field));
	}

	/**
	 * Moving placeholders moves the hidden links they stand for.
	 */
	public void testMovedPlaceholdersMoveTheirLinks() {
		becomeUser(_reader);
		String link = link(_hidden, HIDDEN_LABEL);
		String mention = mention(_hidden, HIDDEN_LABEL);
		AbstractFieldModel field = field(new StructuredText("<p>A " + link + " B " + mention + " C</p>"), true);
		ReactWysiwygControl editor = control(field);

		List<String> placeholders = placeholders(clientValue(editor));
		assertEquals(2, placeholders.size());
		send(editor, "<p>A " + placeholders.get(1) + " B " + placeholders.get(0) + " C</p>");

		assertEquals("<p>A " + mention + " B " + link + " C</p>", storedSource(field));
	}

	/**
	 * Each copy of a placeholder in the same editor becomes a copy of the hidden link.
	 */
	public void testCopiedPlaceholderCopiesLink() {
		becomeUser(_reader);
		String link = link(_hidden, HIDDEN_LABEL);
		AbstractFieldModel field = field(textWith(link), true);
		ReactWysiwygControl editor = control(field);

		String placeholder = placeholders(clientValue(editor)).get(0);
		send(editor, "<p>" + placeholder + " and " + placeholder + "</p>");

		assertEquals("<p>" + link + " and " + link + "</p>", storedSource(field));
	}

	/**
	 * Two equal links of one text get placeholders of their own, so that the client cannot tell
	 * that they name the same object.
	 */
	public void testEqualLinksGetPlaceholdersOfTheirOwn() {
		becomeUser(_reader);
		String link = link(_hidden, HIDDEN_LABEL);
		ReactWysiwygControl editor = control(field(new StructuredText("<p>" + link + " " + link + "</p>"), true));

		List<String> placeholders = placeholders(clientValue(editor));
		assertEquals(2, placeholders.size());
		assertFalse(placeholders.get(0).equals(placeholders.get(1)));
	}

	/**
	 * A placeholder whose token this editor did not hand out brings in no link: neither a made up
	 * token nor one of the form the editor's own tokens have.
	 */
	public void testUnknownTokenBringsInNoLink() {
		becomeUser(_reader);
		AbstractFieldModel field = field(textWith(link(_hidden, HIDDEN_LABEL)), true);
		ReactWysiwygControl editor = control(field);
		String own = token(placeholders(clientValue(editor)).get(0));
		String sameForm = (own.charAt(0) == '0' ? "1" : "0") + own.substring(1);

		send(editor, "<p>A " + placeholder(sameForm) + " B " + placeholder("x") + " C</p>");

		assertEquals("<p>A  B  C</p>", storedSource(field));
	}

	/**
	 * A placeholder copied from another editor brings in no link, also where both editors mask a
	 * link: the tokens of one editor are none of another.
	 */
	public void testPlaceholderOfAnotherEditorBringsInNoLink() {
		becomeUser(_reader);
		ReactWysiwygControl other = control(field(textWith(link(_hidden, HIDDEN_LABEL)), true));
		String foreign = placeholders(clientValue(other)).get(0);
		AbstractFieldModel field = field(textWith(mention(_hidden, HIDDEN_LABEL)), true);
		ReactWysiwygControl editor = control(field);

		send(editor, "<p>Text " + foreign + "</p>");

		assertEquals("<p>Text </p>", storedSource(field));
	}

	/**
	 * When the editor shows the text of another object, a token of the former text brings in
	 * nothing, and an equal link of the new text gets a token of its own.
	 */
	public void testSwitchToAnotherObjectForgetsTokens() {
		String link = link(_hidden, HIDDEN_LABEL);
		TLObject first = topicWithText("first", "<p>First " + link + "</p>");
		TLObject second = topicWithText("second", "<p>Second " + link + "</p>");
		becomeUser(_reader);
		AttributeFieldModel field = new AttributeFieldModel(new TLObjectOverlay(first), textPart());
		ReactWysiwygControl editor = control(field);
		String former = placeholders(clientValue(editor)).get(0);

		field.setObject(new TLObjectOverlay(second));
		String current = placeholders(clientValue(editor)).get(0);
		assertFalse("The equal link of the new text has a token of its own.", former.equals(current));
		send(editor, "<p>Second " + former + "</p>");

		assertEquals("<p>Second </p>", ((StructuredText) field.getValue()).getSourceCode());
	}

	/**
	 * Switching between view and edit mode of the same object keeps the tokens of the text the
	 * client holds.
	 */
	public void testSwitchToEditModeKeepsTokens() {
		String link = link(_hidden, HIDDEN_LABEL);
		TLObject topic = topicWithText("topic", "<p>Text " + link + "</p>");
		becomeUser(_reader);
		AttributeFieldModel field = new AttributeFieldModel(topic, textPart());
		ReactWysiwygControl editor = control(field);
		String received = clientValue(editor);

		field.setObject(new TLObjectOverlay(topic));
		assertEquals(received, clientValue(editor));
		send(editor, received.replace("Text", "Edited"));

		assertEquals("<p>Edited " + link + "</p>", ((StructuredText) field.getValue()).getSourceCode());
	}

	/**
	 * Markup inserted at the cursor masks a link to an object the reader may not discover, and the
	 * link comes back with the text the client reports.
	 */
	@SuppressWarnings("unchecked")
	public void testInsertionMasksUndiscoverableLink() {
		becomeUser(_reader);
		String link = link(_hidden, HIDDEN_LABEL);
		AbstractFieldModel field = field(new StructuredText("<p>Text</p>"), true);
		ReactWysiwygControl editor = control(field);

		editor.insertAtCursor(link);
		Map<String, Object> insert = (Map<String, Object>) editor.scriptingScalarState().get(INSERT);
		String inserted = (String) insert.get(INSERT_HTML);
		assertMasked(inserted, _hidden, HIDDEN_LABEL);
		send(editor, "<p>Text " + inserted + "</p>");

		assertEquals("<p>Text " + link + "</p>", storedSource(field));
	}

	/**
	 * A link of markup inserted at the cursor gets a fresh token, also where the text holds an
	 * equal link already, and both links come back with the text the client reports.
	 */
	@SuppressWarnings("unchecked")
	public void testInsertionGetsFreshTokens() {
		becomeUser(_reader);
		String link = link(_hidden, HIDDEN_LABEL);
		AbstractFieldModel field = field(textWith(link), true);
		ReactWysiwygControl editor = control(field);
		String existing = placeholders(clientValue(editor)).get(0);

		editor.insertAtCursor(link);
		Map<String, Object> insert = (Map<String, Object>) editor.scriptingScalarState().get(INSERT);
		String inserted = (String) insert.get(INSERT_HTML);
		assertFalse(inserted, token(inserted).equals(token(existing)));
		send(editor, "<p>See " + existing + " and " + inserted + "</p>");

		assertEquals("<p>See " + link + " and " + link + "</p>", storedSource(field));
	}

	/**
	 * The wrapper of a masked link is replaced as a whole also where the link stands in formatting
	 * within it.
	 */
	public void testWrapperOfFormattedMaskedLinkIsReplacedAsAWhole() {
		becomeUser(_reader);
		String wrapper = "<span class=\"" + TLObjectLinkUtil.TL_OBJECT_WRAPPER + "\">"
			+ "<img src=\"/type-icon.png\">&nbsp;<b>" + link(_hidden, HIDDEN_LABEL) + "</b></span>";
		AbstractFieldModel field = field(textWith(wrapper), true);
		ReactWysiwygControl editor = control(field);

		String html = clientValue(editor);
		assertMasked(html, _hidden, HIDDEN_LABEL);
		assertFalse(html, html.contains("type-icon"));
		send(editor, html.replace("for details", "for all details"));

		assertEquals("<p>See " + wrapper + " for all details.</p>", storedSource(field));
	}

	/**
	 * A text property of a configuration that cannot be edited displays a hidden link masked.
	 */
	public void testReadOnlyHtmlPropertyMasksUndiscoverableLink() {
		HtmlConfig config = TypedConfiguration.newConfigItem(HtmlConfig.class);
		config.setText(textWith(link(_hidden, HIDDEN_LABEL)).getSourceCode());
		becomeUser(_reader);

		String html = readOnlyDisplay(config, HtmlConfig.TEXT);

		assertMasked(html, _hidden, HIDDEN_LABEL);
	}

	/**
	 * An internationalized text property of a configuration that cannot be edited displays a
	 * hidden link masked.
	 */
	public void testReadOnlyInternationalizedHtmlPropertyMasksUndiscoverableLink() {
		HtmlConfig config = TypedConfiguration.newConfigItem(HtmlConfig.class);
		String source = textWith(link(_hidden, HIDDEN_LABEL)).getSourceCode();
		config.setHtmlResKey(new DefaultHtmlResKey(ResKey.builder()
			.add(Locale.ENGLISH, source)
			.add(Locale.GERMAN, source)
			.build()));
		becomeUser(_reader);

		String html = readOnlyDisplay(config, HtmlConfig.HTML_RES_KEY);

		assertMasked(html, _hidden, HIDDEN_LABEL);
	}

	/**
	 * The wrapper of a masked link, which holds the icon of the object's type, is replaced as a
	 * whole, and comes back with the link.
	 */
	public void testWrapperOfMaskedLinkIsReplacedAsAWhole() {
		becomeUser(_reader);
		String wrapper = "<span class=\"" + TLObjectLinkUtil.TL_OBJECT_WRAPPER + "\"><img src=\"/type-icon.png\">&nbsp;"
			+ link(_hidden, HIDDEN_LABEL) + "</span>";
		AbstractFieldModel field = field(textWith(wrapper), true);
		ReactWysiwygControl editor = control(field);

		String html = clientValue(editor);
		assertMasked(html, _hidden, HIDDEN_LABEL);
		assertFalse(html, html.contains("type-icon"));
		assertFalse(html, html.contains(TLObjectLinkUtil.TL_OBJECT_WRAPPER));
		send(editor, html.replace("for details", "for all details"));

		assertEquals("<p>See " + wrapper + " for all details.</p>", storedSource(field));
	}

	/**
	 * A text of an object that the client sends after the value changed on the server still gets
	 * its hidden links back.
	 */
	public void testTokensSurviveAChangeOfTheValue() {
		String link = link(_hidden, HIDDEN_LABEL);
		TLObject topic = topicWithText("topic", textWith(link).getSourceCode());
		becomeUser(_reader);
		AttributeFieldModel field = new AttributeFieldModel(new TLObjectOverlay(topic), textPart());
		ReactWysiwygControl editor = control(field);
		String received = clientValue(editor);

		field.setValue(new StructuredText("<p>changed on the server</p>"));
		send(editor, received);

		assertEquals(textWith(link).getSourceCode(), ((StructuredText) field.getValue()).getSourceCode());
	}

	/**
	 * An editor of a value that is no attribute of an object forgets the tokens of the former value
	 * when the server sets another value, so that their number does not grow while the editor
	 * lives.
	 */
	public void testEditorWithoutObjectForgetsTokensOfFormerValue() {
		becomeUser(_reader);
		String link = link(_hidden, HIDDEN_LABEL);
		AbstractFieldModel field = field(textWith(link), true);
		ReactWysiwygControl editor = control(field);
		String former = clientValue(editor);

		field.setValue(new StructuredText("<p>Now " + link + "</p>"));
		String current = clientValue(editor);
		assertFalse("The link of the new value has a new token.",
			placeholders(former).get(0).equals(placeholders(current).get(0)));
		send(editor, former);

		assertEquals("<p>See  for details.</p>", storedSource(field));
	}

	/**
	 * The first line standing for the text where the editor has no room masks a hidden link.
	 */
	public void testPreviewMasksUndiscoverableLink() {
		becomeUser(_reader);

		String preview = WysiwygControlProvider.htmlPreview(mixedText());

		assertEquals("See " + SHOWN_LABEL + " and " + MaskedValues.placeholder() + " for details.", preview);
	}

	/**
	 * The label of a text outside a script masks a hidden link, so that every display of the label
	 * masks it.
	 */
	public void testLabelMasksUndiscoverableLink() {
		becomeUser(_reader);

		String label = MetaLabelProvider.INSTANCE.getLabel(mixedText());

		assertEquals("See " + SHOWN_LABEL + " and " + MaskedValues.placeholder() + " for details.", label);
	}

	/**
	 * The text of a table cell, which the cell is searched and exported by, masks a hidden link.
	 */
	public void testTableCellTextMasksUndiscoverableLink() {
		becomeUser(_reader);

		String text = ColumnProviderService.label(mixedText());

		assertEquals("See " + SHOWN_LABEL + " and " + MaskedValues.placeholder() + " for details.", text);
	}

	/**
	 * A table column of texts filters and sorts by the masked text: a filter for the label of a
	 * hidden link finds nothing, and the sort order does not tell the label.
	 */
	public void testTableColumnFiltersAndSortsByMaskedText() {
		becomeUser(_reader);
		Column<Object, ?> column = ColumnProviderService.getInstance().createColumn(TEXT, ResKey.text(TEXT),
			ColumnType.of(textPart()), Function.identity());
		// Stored, the text of the hidden link sorts after the shown one; masked, it sorts before it.
		StructuredText hidden = textWith(link(_hidden, "zzz"));
		StructuredText shown = textWith(link(_shown, SHOWN_LABEL));

		assertFalse(matches(column, TextFilterState.contains("zzz"), hidden));
		assertTrue(matches(column, TextFilterState.contains(MaskedValues.placeholder()), hidden));
		assertTrue(compare(column, hidden, shown) < 0);
	}

	/**
	 * A secured script converts a text to a string with a hidden link masked, as its result is for
	 * its user.
	 */
	public void testSecuredScriptConvertsMaskedText() throws ParseException {
		becomeUser(_reader);

		Object result = eval("x -> toString($x)", mixedText());

		assertEquals("See " + SHOWN_LABEL + " and " + MaskedValues.placeholder() + " for details.", result);
	}

	/**
	 * An unsecured script converts a text to the string as it is stored, so that a value it stores
	 * does not depend on the user who started it.
	 */
	public void testUnsecuredScriptConvertsStoredText() throws ParseException {
		becomeUser(_reader);
		QueryExecutor executor = QueryExecutor.compile(kb(), model(), search("x -> toString($x)"));
		executor.disableSecurity();

		Object result = executor.execute(mixedText());

		assertEquals("See " + SHOWN_LABEL + " and " + HIDDEN_LABEL + " for details.", result);
	}

	/**
	 * The text of an inherited value, which the editor shows as plain text, masks a hidden link.
	 */
	public void testInheritedValueTextMasksUndiscoverableLink() {
		becomeUser(_reader);
		ReactWysiwygControl editor = control(field(null, true));

		String text = editor.formatValue(mixedText());

		assertTrue(text, text.contains(SHOWN_LABEL));
		assertTrue(text, text.contains(MaskedValues.placeholder()));
		assertFalse(text, text.contains(HIDDEN_LABEL));
	}

	/**
	 * The PDF export of a text masks a hidden link.
	 */
	public void testPdfMasksUndiscoverableLink() throws IOException {
		becomeUser(_reader);
		StringWriter buffer = new StringWriter();
		try (TagWriter out = new TagWriter(buffer)) {
			StructuredTextPDFRenderer.INSTANCE.write(null, out, null, mixedText());
		}

		String pdfSource = buffer.toString();
		assertTrue(pdfSource, pdfSource.contains(SHOWN_LABEL));
		assertTrue(pdfSource, pdfSource.contains(MaskedValues.placeholder()));
		assertFalse(pdfSource, pdfSource.contains(HIDDEN_LABEL));
		assertFalse(pdfSource, pdfSource.contains(idArgument(_hidden)));
	}

	/**
	 * The Excel export of a text masks a hidden link.
	 */
	public void testExcelMasksUndiscoverableLink() throws IOException {
		becomeUser(_reader);
		try (XSSFWorkbook workbook = new XSSFWorkbook()) {
			Cell cell = workbook.createSheet("Data").createRow(0).createCell(0);

			new StructuredTextExcelHandler().setValue(cell, workbook, mixedText(), null);

			String exported = cell.getRichStringCellValue().getString();
			assertTrue(exported, exported.contains(SHOWN_LABEL));
			assertTrue(exported, exported.contains(MaskedValues.placeholder()));
			assertFalse(exported, exported.contains(HIDDEN_LABEL));
		}
	}

	/**
	 * Asserts that the given client state holds no label and no identity of the given object, but
	 * the placeholder of a masked element.
	 */
	private static void assertMasked(String json, TLObject hidden, String label) {
		assertFalse("The client receives the label of an object the reader may not discover: " + json,
			json.contains(label));
		assertFalse("The client receives the identity of an object the reader may not discover: " + json,
			json.contains(idArgument(hidden)));
		assertTrue("The client receives no placeholder for the masked object: " + json,
			json.contains(MaskedValues.placeholder()));
	}

	/**
	 * The argument of a link destination identifying the given object, as it occurs in the
	 * {@code href} of a link to it.
	 */
	private static String idArgument(TLObject object) {
		Object id = TLObjectLinkUtil.getObjectArgumentsMap(href(object)).get("id");
		assertNotNull("The link destination identifies the object.", id);
		return "id=" + id;
	}

	private static String href(TLObject object) {
		return TLObjectLinkUtil.getLinkDestination(object, null);
	}

	/** An object link as the editor stores it for a link. */
	private static String link(TLObject object, String label) {
		return anchor(href(object), label);
	}

	/** An object link to the given destination, as the editor stores it for a link. */
	private static String anchor(String href, String label) {
		return "<a class=\"" + TLObjectLinkUtil.TL_OBJECT + "\" href=\"" + href.replace("&", "&amp;") + "\">" + label
			+ "</a>";
	}

	/** An object link whose class is written with a character reference for the letter "O". */
	private static String encodedClassLink(TLObject object, String label) {
		return link(object, label).replace(TLObjectLinkUtil.TL_OBJECT, TLObjectLinkUtil.TL_OBJECT.replace("O", "&#79;"));
	}

	/** An object link as the editor stores it for a mention presented as chip. */
	private static String mention(TLObject object, String label) {
		return "<a class=\"" + TLObjectLinkUtil.TL_OBJECT + "\" data-mention=\"" + MENTION_TRIGGER + "\" href=\""
			+ href(object).replace("&", "&amp;") + "\">" + label + "</a>";
	}


	private static StructuredText textWith(String link) {
		return new StructuredText("<p>See " + link + " for details.</p>");
	}

	/**
	 * The HTML that the display of the given property shows while the property cannot be edited.
	 */
	private String readOnlyDisplay(HtmlConfig config, String propertyName) {
		PropertyDescriptor property = config.descriptor().getProperty(propertyName);
		ConfigFieldModel model = ConfigControlService.getInstance().createModel(config, property);
		model.setEditable(false);
		ReactControl control = ConfigControlService.getInstance().createControl(_context, model);
		assertTrue("Not a rendered text: " + control, control instanceof ReactRenderedTextControl);
		Map<String, Object> state = ((ReactRenderedTextControl) control).getDisplay().scriptingScalarState();
		assertNull(state.get(ReactHtmlControl.ERROR));
		return (String) state.get(ReactHtmlControl.HTML);
	}

	/** The formatted text of a topic. */
	private static TLStructuredTypePart textPart() {
		return ((TLClass) TLModelUtil.findType(TOPIC)).getPartOrFail(TEXT);
	}

	/** A topic {@link #_reader} may read, with the given formatted text. */
	private TLObject topicWithText(String name, String html) {
		TLObject result = newObject(TOPIC, name);
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			result.tUpdateByName(READER, _reader);
			result.tUpdateByName(TEXT, new StructuredText(html));
			tx.commit();
		}
		return result;
	}

	/** A text with a link to {@link #_shown} and one to {@link #_hidden}. */
	private StructuredText mixedText() {
		return textWith(link(_shown, SHOWN_LABEL) + " and " + link(_hidden, HIDDEN_LABEL));
	}

	private static <V> boolean matches(Column<Object, V> column, FilterState state, Object row) {
		return column.filter().orElseThrow().predicate(state).test(column.value(row));
	}

	private static <V> int compare(Column<Object, V> column, Object row1, Object row2) {
		return column.sort().orElseThrow().comparator().compare(column.value(row1), column.value(row2));
	}

	/** The text the client received from the given control. */
	private static String clientValue(ReactWysiwygControl control) {
		return (String) control.scriptingScalarState().get(FieldState.VALUE__PROP);
	}

	/** Sends the given text as the client does after an edit. */
	private static void send(ReactWysiwygControl editor, String html) {
		editor.executeCommand(CMD_VALUE_CHANGED, Map.of(ARG_VALUE, html));
	}

	/** The source of the text the given field holds. */
	private static String storedSource(AbstractFieldModel field) {
		return ((StructuredText) field.getValue()).getSourceCode();
	}

	/** The placeholders of masked object links in the given text of the client, in their order. */
	private static List<String> placeholders(String html) {
		List<String> result = new ArrayList<>();
		Matcher matcher = PLACEHOLDER.matcher(html);
		while (matcher.find()) {
			result.add(matcher.group());
		}
		return result;
	}

	/** The token of the given placeholder. */
	private static String token(String placeholder) {
		Matcher matcher = PLACEHOLDER.matcher(placeholder);
		assertTrue(placeholder, matcher.matches());
		return matcher.group(1);
	}

	/** A placeholder of a masked object link with the given token, as the client writes it. */
	private static String placeholder(String token) {
		return "<span data-masked=\"" + token + "\">" + MaskedValues.placeholder() + "</span>";
	}

	/** The text of the given message to the user. */
	private static String text(HTMLFragment message) throws IOException {
		StringWriter buffer = new StringWriter();
		try (TagWriter out = new TagWriter(buffer)) {
			message.write(DummyDisplayContext.newInstance(), out);
		}
		return buffer.toString();
	}

	private static AbstractFieldModel field(StructuredText text, boolean editable) {
		AbstractFieldModel result = new AbstractFieldModel(text);
		result.setEditable(editable);
		return result;
	}

	private ReactWysiwygControl control(AbstractFieldModel field) {
		return new ReactWysiwygControl(_context, field);
	}

	/**
	 * Navigator displaying every object, recording what it was asked to display.
	 */
	private static final class Targets implements ObjectNavigator {

		private final List<Object> _shownObjects = new ArrayList<>();

		@Override
		public boolean canShow(Object value) {
			return true;
		}

		@Override
		public void show(ReactContext context, Object value) {
			_shownObjects.add(value);
		}

		List<Object> shown() {
			return _shownObjects;
		}
	}

	/**
	 * Collects the error messages to the user.
	 */
	private static final class Messages implements ErrorSink {

		private final List<HTMLFragment> _errors = new ArrayList<>();

		@Override
		public void showError(HTMLFragment content) {
			_errors.add(content);
		}

		@Override
		public void showWarning(HTMLFragment content) {
			// Not part of what is tested here.
		}

		@Override
		public void showInfo(HTMLFragment content) {
			// Not part of what is tested here.
		}

		List<HTMLFragment> errors() {
			return _errors;
		}
	}

	/**
	 * The suite installing the test model with its access rights, and starting the services that
	 * decide about the access rights and build and resolve the links to the objects.
	 */
	public static Test suite() {
		Test kbTest = KBSetup.getSingleKBTest(TestMaskedObjectLinks.class,
			ServiceTestSetup.createStarterFactoryForModules(getModules(
				AccessManager.Module.INSTANCE,
				TLSecurityDeviceManager.Module.INSTANCE,
				InitialRolesManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				BookmarkService.Module.INSTANCE,
				TypeIndex.Module.INSTANCE,
				FormatterService.Module.INSTANCE,
				MimeTypesModule.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE,
				SafeHTML.Module.INSTANCE,
				ConfigControlService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE)));
		String configFile = CustomPropertiesDecorator.createFileName(TestMaskedObjectLinks.class, CONFIG_FILE);
		return TLTestSetup.createTLTestSetup(TestUtils.doNotMerge(new CustomPropertiesSetup(kbTest, configFile, true)));
	}

}
