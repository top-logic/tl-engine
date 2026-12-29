/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.wysiwyg.ui;

import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.Test;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.TestUtils;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;
import test.com.top_logic.layout.TestControl;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.encryption.SecureRandomService;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.component.ControlSupport;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.model.FormContext;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.wysiwyg.ui.ObjectLinkViews;
import com.top_logic.layout.wysiwyg.ui.OpenTLObjectLink;
import com.top_logic.layout.wysiwyg.ui.StructuredText;
import com.top_logic.layout.wysiwyg.ui.StructuredTextConfigService;
import com.top_logic.layout.wysiwyg.ui.StructuredTextControl;
import com.top_logic.layout.wysiwyg.ui.StructuredTextFieldFactory;
import com.top_logic.layout.wysiwyg.ui.TLObjectLinkUtil;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.mig.html.layout.LayoutUtils;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.AbstractCommandHandler;
import com.top_logic.tool.boundsec.BoundCheckerService;
import com.top_logic.tool.boundsec.CommandHandlerFactory;
import com.top_logic.tool.boundsec.HandlerResult;
import com.top_logic.tool.boundsec.commandhandlers.BookmarkService;
import com.top_logic.tool.boundsec.commandhandlers.GotoHandler;
import com.top_logic.tool.boundsec.commandhandlers.SetComponentModelCommand;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.error.TopLogicSecurityException;
import com.top_logic.util.model.ModelService;

/**
 * Tests that {@link StructuredTextControl} of the classic UI applies the rule for a masked element
 * to the object links of a formatted text: a reader who may not discover the linked object
 * receives a placeholder, and no label, no link, no identity and no type icon of the object.
 * Saving the text keeps each hidden link that the reader did not delete, and keeps a link that the
 * client sends only if the reader may discover its object. Following a link to an object that the
 * reader may not discover gets the answer of a link to an object that does not exist. The markup
 * of a link in characters that the client receives is masked as well. The display offers a link
 * only if the open command of a click can open its object: with the default command, if the goto
 * check of the view that would show it allows it, whatever the Read right of the reader on the
 * object is.
 *
 * <p>
 * The test model {@value #MODULE} and its access rights are installed from the configuration next
 * to this class: a topic may be read, and thereby discovered, by its reader and its navigator, and
 * discovered, but not read, by its finder. The view of a topic shows it to its reader and its
 * finder only, see {@link #setUp()}. The {@link #_reader} is reader of {@link #_shown}, finder of
 * {@link #_found}, navigator of {@link #_navigated}, and nothing of {@link #_hidden}.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestStructuredTextControlMasking extends TestControl {

	/** Name of the test model module. */
	private static final String MODULE = "TestStructuredTextControlMasking";

	/** Qualified name of the test type. */
	private static final String TOPIC = MODULE + ":Topic";

	/** Name of the name attribute of a topic. */
	private static final String NAME = "name";

	/** Name of the reference to the person holding the reader role on a topic. */
	private static final String READER = "reader";

	/** Name of the reference to the person holding the finder role on a topic. */
	private static final String FINDER = "finder";

	/** Name of the reference to the person holding the navigator role on a topic. */
	private static final String NAVIGATOR = "navigator";

	/** The role that may read a topic and see it in its view. */
	private static final String READER_ROLE = MODULE + ".Reader";

	/** The role that may discover, but not read a topic, and see it in its view. */
	private static final String FINDER_ROLE = MODULE + ".Finder";

	/** The CSS class of the type icon of a topic, see the test model. */
	private static final String TYPE_ICON = "fa-flask";

	/** The label of {@link #_hidden}, which the stored text gives the link to it. */
	private static final String HIDDEN_LABEL = "hiddenTopic";

	/** The label of {@link #_shown}, which the stored text gives the link to it. */
	private static final String SHOWN_LABEL = "shownTopic";

	/** The label of {@link #_found}, which the stored text gives the link to it. */
	private static final String FOUND_LABEL = "foundTopic";

	/** The label of {@link #_navigated}, which the stored text gives the link to it. */
	private static final String NAVIGATED_LABEL = "navigatedTopic";

	/** The message of {@link RefusingOpenCommand}. */
	private static final String REFUSAL = "Opening refused by the view.";

	/**
	 * A text that the HTML check refuses: the browser reads an element with an event attribute
	 * from it.
	 */
	private static final String REFUSED = "<p><!--><img src=\"x\" onerror=\"window.tlProbe=1\">--></p>";

	/** A link destination naming an object that does not exist. */
	private static final String GONE_HREF = "?id=987654321&branch=1&type=GenericObject";

	/** The label of the link to {@link #GONE_HREF}. */
	private static final String GONE_LABEL = "goneTopic";

	/** The command the client sends when the text of the editor changed. */
	private static final String CMD_VALUE_CHANGED = "valueChanged";

	/** A placeholder of a masked object link in the text of the client. */
	private static final Pattern PLACEHOLDER = Pattern.compile("<span data-masked=\"([^\"]*)\">[^<]*</span>");

	/** The text that the editor sends to the client, in the element that the client editor replaces. */
	private static final Pattern EDITOR_CONTENT = Pattern.compile("-content\">(.*?)</div><script", Pattern.DOTALL);

	/**
	 * Name of the untyped configuration file next to this class; the typed configuration file
	 * installing the test model and its access rights is derived from it.
	 */
	private static final String CONFIG_FILE = "TestStructuredTextControlMasking.xml";

	/**
	 * May read {@link #_shown} and {@link #_navigated}, discover {@link #_found}, and not discover
	 * {@link #_hidden}.
	 */
	private Person _reader;

	/** A topic {@link #_reader} may read and see in its view. */
	private TLObject _shown;

	/** A topic {@link #_reader} may discover, but not read, and may see in its view. */
	private TLObject _found;

	/** A topic {@link #_reader} may read, but may not see in its view. */
	private TLObject _navigated;

	/** A topic {@link #_reader} may not discover. */
	private TLObject _hidden;

	/** The view of a topic: the goto target of {@link #_departure}. */
	private LayoutComponent _topicView;

	/** The component that shows the texts and from which a click follows a link. */
	private LayoutComponent _departure;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		// As a request does when it starts: the knowledge base needs the revision of the session of
		// the layout to replace its cached links, e.g. when it reads the groups of a person.
		HistoryUtils.updateSessionRevision();
		_reader = TestPerson.createPerson("structuredTextMaskingReader");
		_shown = newTopic(SHOWN_LABEL);
		_found = newTopic(FOUND_LABEL);
		_navigated = newTopic(NAVIGATED_LABEL);
		_hidden = newTopic(HIDDEN_LABEL);
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_shown.tUpdateByName(READER, _reader);
			_found.tUpdateByName(FINDER, _reader);
			_navigated.tUpdateByName(NAVIGATOR, _reader);
			tx.commit();
		}
		// The component that shows the texts names the view of a topic as its goto target. The view
		// has access rights of its own, which differ from the Read right of the model: its reader
		// and its finder may see a topic in it, its navigator may not.
		ObjectLinkViews.View topicView = ObjectLinkViews.viewFor(
			Set.of(BoundedRole.getRoleByName(READER_ROLE), BoundedRole.getRoleByName(FINDER_ROLE)));
		_topicView = topicView;
		_departure =
			ObjectLinkViews.addDeparture(component().getMainLayout(), TLModelUtil.findType(TOPIC), topicView);
		// As the dispatcher of a command does, for the display and for a click on a link.
		LayoutUtils.setContextComponent(displayContext(), _departure);
	}

	@Override
	protected void tearDown() throws Exception {
		_topicView = null;
		_departure = null;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_shown.tDelete();
			_found.tDelete();
			_navigated.tDelete();
			_hidden.tDelete();
			tx.commit();
		}
		TestPerson.deletePersonAndUser(_reader);
		_reader = null;
		_shown = null;
		_found = null;
		_navigated = null;
		_hidden = null;
		super.tearDown();
	}

	/**
	 * Runs the test body with the access checks of the user set by {@link #becomeUser(Person)}; the
	 * fixture is created without them.
	 */
	@Override
	protected void runTest() throws Throwable {
		TLContextManager.<Void, Throwable, RuntimeException> inPersonContext(null, () -> {
			super.runTest();
			return null;
		});
	}

	/**
	 * The read-only display of a text sends no label, no identity and no type icon of a linked
	 * object the reader may not discover, but a placeholder in its place.
	 */
	public void testDisplayMasksUndiscoverableLink() {
		becomeUser(_reader);
		String html = writeControl(control(field(textWith(link(_hidden, HIDDEN_LABEL)), false)));

		assertMasked(html, _hidden, HIDDEN_LABEL);
	}

	/**
	 * The editor of a text sends no label and no identity of a linked object the reader may not
	 * discover, but a placeholder in its place.
	 */
	public void testEditorMasksUndiscoverableLink() {
		becomeUser(_reader);
		String html = writeControl(control(field(textWith(link(_hidden, HIDDEN_LABEL)), true)));

		assertMasked(html, _hidden, HIDDEN_LABEL);
	}

	/**
	 * A link whose class is written with a character reference is an object link for the parser
	 * and the browser, and is masked like any other.
	 */
	public void testLinkWithEncodedClassIsMasked() {
		becomeUser(_reader);
		String link = link(_hidden, HIDDEN_LABEL).replace(TLObjectLinkUtil.TL_OBJECT,
			TLObjectLinkUtil.TL_OBJECT.replace("O", "&#79;"));
		String html = writeControl(control(field(textWith(link), false)));

		assertMasked(html, _hidden, HIDDEN_LABEL);
	}

	/**
	 * The control writes a CDATA section as text, so the client shows the markup of a link in it as
	 * characters, with the label and the identity of the object: it is masked as well.
	 */
	public void testLinkInCdataSectionIsMasked() {
		becomeUser(_reader);
		String text = "<p>See <![CDATA[>" + link(_hidden, HIDDEN_LABEL) + "]]> for details.</p>";
		String html = writeControl(control(field(new StructuredText(text), false)));

		assertMasked(html, _hidden, HIDDEN_LABEL);
	}

	/**
	 * A text that the HTML check refuses is shown as plain text: its characters, with the markup
	 * of a link in a CDATA section, are masked as well.
	 */
	public void testLinkInCdataSectionOfRefusedTextIsMasked() {
		becomeUser(_reader);
		String text = REFUSED + "<p>See <![CDATA[" + link(_hidden, HIDDEN_LABEL) + "]]> for details.</p>";
		String html = writeAcceptingWarnings(control(field(new StructuredText(text), false)));

		assertTrue("The text is not shown as plain text: " + html, html.contains("&lt;![CDATA["));
		assertMasked(html, _hidden, HIDDEN_LABEL);
	}

	/**
	 * A comment in a script in which the start of another script keeps the end tag of the script in
	 * the script for the browser. Masking only the link markup in the comment would remove this
	 * start, end the script early and build the image with the event attribute after it, for every
	 * user, as the link names no object. The display and the editor build no element that the
	 * stored text does not have.
	 */
	public void testMaskingInScriptCommentBuildsNoElement() {
		becomeUser(_reader);
		String text = "<p>a</p><script type=\"text/tlscript\"><!--" + anchor(GONE_HREF, GONE_LABEL).replace(GONE_LABEL, "<script>")
			+ "</script><img src=x onerror=\"window.tlProbe=1\">--></script>";

		assertNoImage(writeAcceptingWarnings(control(field(new StructuredText(text), false))));
		assertNoImage(writeAcceptingWarnings(control(field(new StructuredText(text), true))));
	}

	/**
	 * A comment that starts with a hyphen before a link whose label is a hyphen. Keeping only the
	 * label of the link, for a reader who may discover its object but whose click cannot open it,
	 * would end the comment early and build the image with the event attribute after it.
	 */
	public void testUnlinkingInCommentBuildsNoElement() {
		becomeUser(_reader);
		String text = "<p><!---" + link(_navigated, "-") + "><img src=x onerror=\"window.tlProbe=1\">--></p>";

		assertNoImage(writeAcceptingWarnings(control(field(new StructuredText(text), false))));
	}

	/**
	 * A start tag of a link in a comment without its end tag, whose label follows the comment as
	 * text up to the end tag: the label is masked as well.
	 */
	public void testLabelAfterStartTagInCommentIsMasked() {
		assertMaskedInDisplayAndEditor("<p>See <!--" + startTag(_hidden) + "-->" + HIDDEN_LABEL + "</a> for details.</p>");
	}

	/**
	 * A start tag of a link in a comment, with no end tag after it: the label that follows the
	 * comment is masked as well.
	 */
	public void testLabelAfterStartTagWithoutEndTagIsMasked() {
		assertMaskedInDisplayAndEditor("<p>See <!--" + startTag(_hidden) + "-->" + HIDDEN_LABEL + " for details.</p>");
	}

	/**
	 * The label of a link whose start tag stands in a comment can stand in the value of an
	 * attribute of an element that follows the comment: it is masked as well.
	 */
	public void testLabelInAttributeAfterStartTagIsMasked() {
		assertMaskedInDisplayAndEditor("<p>See <!--" + startTag(_hidden) + "--><span title=\"" + HIDDEN_LABEL
			+ "\">x</span></a> for details.</p>");
	}

	/**
	 * The label of a link whose start tag stands in a comment without an end tag ends with the
	 * element that holds the comment: the next paragraph and the link in it stay, in the display
	 * and in the text that a save in the editor stores.
	 */
	public void testLabelAfterStartTagEndsWithItsElement() {
		becomeUser(_reader);
		String next = "<p>Next paragraph with " + link(_found, FOUND_LABEL) + ".</p>";
		String text = "<p>See <!--" + startTag(_hidden) + "-->" + HIDDEN_LABEL + ".</p>" + next;

		String display = writeControl(control(field(new StructuredText(text), false)));
		assertNoTraceOfHidden(display);
		assertTrue(display, display.contains("Next paragraph with "));
		assertLinked(display, _found, FOUND_LABEL);

		FormField field = field(new StructuredText(text), true);
		StructuredTextControl editor = control(field);
		send(editor, clientText(writeControl(editor)));
		assertTrue(storedSource(field), storedSource(field).endsWith(next));
	}

	/**
	 * The label of a link whose start tag stands in a comment without an end tag ends at the next
	 * link, as the browser ends a link where the next one starts: the label of the next link stays.
	 */
	public void testLabelAfterStartTagEndsAtNextLink() {
		becomeUser(_reader);
		String text = "<p>See <!--" + startTag(_hidden) + "-->" + HIDDEN_LABEL + " and " + link(_found, FOUND_LABEL)
			+ ".</p>";

		String display = writeControl(control(field(new StructuredText(text), false)));
		assertNoTraceOfHidden(display);
		assertLinked(display, _found, FOUND_LABEL);
	}

	/**
	 * The label of a link whose start tag stands in a comment between two paragraphs, without an
	 * end tag, ends at the start of the next paragraph: the text and the image of the following
	 * paragraphs stay, in the display and in the text that a save in the editor stores.
	 */
	public void testLabelAfterStartTagAtTopLevelEndsAtNextBlock() {
		becomeUser(_reader);
		String text = "<p>Intro</p><!--" + startTag(_hidden) + ">-->" + HIDDEN_LABEL
			+ "<p>Report text <img src=\"data:image/png;base64,AAAA\" alt=\"chart\" /></p><p>Conclusion</p>";

		String display = writeControl(control(field(new StructuredText(text), false)));
		assertNoTraceOfHidden(display);
		assertRestOfReportKept(display);

		FormField field = field(new StructuredText(text), true);
		StructuredTextControl editor = control(field);
		send(editor, clientText(writeControl(editor)));
		assertRestOfReportKept(storedSource(field));
	}

	/**
	 * The label of a link whose start tag stands in a comment without an end tag ends at the
	 * placeholder of the next hidden link: a save in the editor keeps the next hidden link.
	 */
	public void testLabelAfterStartTagEndsAtPlaceholder() {
		becomeUser(_reader);
		String next = link(_hidden, "otherLabel");
		String text = "<p>See <!--" + startTag(_hidden) + ">-->" + HIDDEN_LABEL + " and " + next + " more.</p>";
		FormField field = field(new StructuredText(text), true);
		StructuredTextControl editor = control(field);

		String output = writeControl(editor);
		assertNoTraceOfHidden(output);
		send(editor, clientText(output));

		assertTrue(storedSource(field), storedSource(field).contains(next + " more."));
	}

	/**
	 * A second start tag of a hidden link without an end tag in the label of a first one starts
	 * its own label: the label of the second link is masked as well.
	 */
	public void testSecondStartTagInLabelStartsItsOwnLabel() {
		assertMaskedInDisplayAndEditor("<p><!--" + startTag(_hidden) + ">-->x<!--</a>" + startTag(_hidden) + ">-->"
			+ HIDDEN_LABEL + " tail</p>");
	}

	/**
	 * The label of a link whose start tag stands in a comment without an end tag ends at the
	 * wrapper of the next link: the wrapper and the icon of the next link stay, in the display and
	 * in the text that a save in the editor stores.
	 */
	public void testLabelAfterStartTagEndsAtWrapperOfNextLink() {
		becomeUser(_reader);
		String text = "<p>See <!--" + startTag(_hidden) + ">-->" + HIDDEN_LABEL + " <span class=\""
			+ TLObjectLinkUtil.TL_OBJECT_WRAPPER + "\"><img src=\"/icon.svg\" alt=\"\" /> " + link(_found, FOUND_LABEL)
			+ "</span> tail</p>";

		String display = writeControl(control(field(new StructuredText(text), false)));
		assertNoTraceOfHidden(display);
		assertWrapperKept(display);
		assertLinked(display, _found, FOUND_LABEL);

		FormField field = field(new StructuredText(text), true);
		StructuredTextControl editor = control(field);
		send(editor, clientText(writeControl(editor)));
		assertWrapperKept(storedSource(field));
	}

	/**
	 * Asserts that the given output holds the paragraphs after the masked label in
	 * {@link #testLabelAfterStartTagAtTopLevelEndsAtNextBlock()}.
	 */
	private static void assertRestOfReportKept(String output) {
		assertTrue(output, output.contains("Report text "));
		assertTrue(output, output.contains("src=\"data:image/png;base64,AAAA\""));
		assertTrue(output, output.contains("alt=\"chart\""));
		assertTrue(output, output.contains("Conclusion"));
	}

	/**
	 * Asserts that the given output holds the wrapper of the link after the masked label in
	 * {@link #testLabelAfterStartTagEndsAtWrapperOfNextLink()}, with its class and its icon.
	 */
	private static void assertWrapperKept(String output) {
		assertFalse(output, output.contains("class=\"" + MaskedValues.placeholder() + "\""));
		assertTrue(output, output.contains("class=\"" + TLObjectLinkUtil.TL_OBJECT_WRAPPER + "\""));
		assertTrue(output, output.contains("src=\"/icon.svg\""));
	}

	/**
	 * The characters of a wrapper around the markup of a hidden link, with the icon of its type, are
	 * masked together with the link.
	 */
	public void testWrapperCharactersOfHiddenLinkAreMasked() {
		String wrapper = "<span class=\"" + TLObjectLinkUtil.TL_OBJECT_WRAPPER + "\"><span><i class=\"fas " + TYPE_ICON
			+ "\"></i></span>&nbsp;" + link(_hidden, HIDDEN_LABEL) + "</span>";
		String escaped = wrapper.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
		assertMaskedInDisplayAndEditor("<p>See " + escaped + " for details.</p>");
	}

	/**
	 * The markup of a link in a comment reaches the client in the comment: it is masked as well,
	 * in the display and in the editor.
	 */
	public void testLinkInCommentIsMasked() {
		assertMaskedInDisplayAndEditor("<p>See <!-- " + link(_hidden, HIDDEN_LABEL) + " --> for details.</p>");
	}

	/**
	 * The markup of a link in a comment in a CDATA section, which the client shows as characters,
	 * is masked as well.
	 */
	public void testLinkInCommentOfCdataSectionIsMasked() {
		assertMaskedInDisplayAndEditor(
			"<p>See <![CDATA[<!-- " + link(_hidden, HIDDEN_LABEL) + " -->]]> for details.</p>");
	}

	/**
	 * The markup of a link in the content of a <code>textarea</code> or a <code>title</code> in a
	 * CDATA section, which the client shows as characters, is masked as well.
	 */
	public void testLinkInTextareaAndTitleOfCdataSectionIsMasked() {
		String link = link(_hidden, HIDDEN_LABEL);
		assertMaskedInDisplayAndEditor("<p>See <![CDATA[<textarea>" + link + "</textarea><title>" + link
			+ "</title>]]> for details.</p>");
	}

	/**
	 * The markup of a link written with character references gives the client the same
	 * characters as the markup in a CDATA section: it is masked in the same way.
	 */
	public void testEscapedLinkMarkupIsMasked() {
		String escaped = link(_hidden, HIDDEN_LABEL).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
		assertMaskedInDisplayAndEditor("<p>See " + escaped + " for details.</p>");
	}

	/**
	 * The editor gets the text of a CDATA section with the markup of a link in it masked as well.
	 */
	public void testEditorMasksLinkInCdataSection() {
		becomeUser(_reader);
		String text = "<p>See <![CDATA[>" + link(_hidden, HIDDEN_LABEL) + "]]> for details.</p>";
		String html = writeControl(control(field(new StructuredText(text), true)));

		assertMasked(html, _hidden, HIDDEN_LABEL);
	}

	/**
	 * A link in a comment of a script is no element for the XML parser of the control, but the
	 * browser ends the script at its first end tag and reads the link that follows: it is masked as
	 * well.
	 */
	public void testLinkInScriptCommentIsMasked() {
		becomeUser(_reader);
		String text = "<p>See</p><script type=\"text/tlscript\"><!--</script>" + link(_hidden, HIDDEN_LABEL)
			+ "--></script>";
		String html = writeControl(control(field(new StructuredText(text), false)));

		assertMasked(html, _hidden, HIDDEN_LABEL);
	}

	/**
	 * A text that reaches a displayed editor later, as an update of the value, is masked as well.
	 */
	public void testUpdatedTextMasksUndiscoverableLink() {
		becomeUser(_reader);
		FormField field = field(textWith(link(_shown, SHOWN_LABEL)), true);
		StructuredTextControl editor = control(field);
		writeControl(editor);

		field.setValue(textWith(link(_hidden, HIDDEN_LABEL)));

		StringWriter update = new StringWriter();
		revalidate(editor, update);
		assertMasked(update.toString(), _hidden, HIDDEN_LABEL);
	}

	/**
	 * A linked object that the view shows to the reader is shown as before, with its label, its
	 * link and the icon of its type.
	 */
	public void testOpenableLinkIsShown() {
		becomeUser(_reader);
		String html = writeControl(control(field(textWith(link(_shown, SHOWN_LABEL)), false)));

		assertLinked(html, _shown, SHOWN_LABEL);
	}

	/**
	 * A linked object that the view shows to the reader is offered as a link, also if the reader
	 * may discover, but not read it: the goto check of the view decides, not the Read right.
	 */
	public void testLinkThatTheViewOpensIsShownWithoutReadRight() {
		becomeUser(_reader);
		String html = writeControl(control(field(textWith(link(_found, FOUND_LABEL)), false)));

		assertLinked(html, _found, FOUND_LABEL);
	}

	/**
	 * A link whose destination names no existing object is masked as well, also for a user who
	 * may discover every object.
	 */
	public void testLinkToNoObjectIsMasked() {
		becomeUser(PersonManager.getManager().getRoot());
		String html = writeControl(control(field(textWith(anchor(GONE_HREF, GONE_LABEL)), false)));

		assertFalse(html, html.contains(GONE_LABEL));
		assertTrue(html, html.contains(MaskedValues.placeholder()));
	}

	/**
	 * Following a link to an object the reader may not discover does not ask for the open command
	 * of the object's type, and is answered as a link to an object that does not exist: a crafted
	 * link must not tell whether the object exists.
	 */
	public void testFollowingLinkToUndiscoverableObjectLeadsNowhere() {
		becomeUser(_reader);
		StructuredTextControl display = displayFollowingLinks(textWith(link(_hidden, HIDDEN_LABEL)));

		String hiddenAnswer = follow(display, href(_hidden));
		String goneAnswer = follow(display, GONE_HREF);

		assertNull("A hidden object is opened.", _topicView.getModel());
		assertTrue(hiddenAnswer, hiddenAnswer.startsWith("error"));
		assertEquals("A hidden object is answered differently from an object that does not exist.",
			goneAnswer, hiddenAnswer);
	}

	/**
	 * Following a link to an object that the view shows to the reader opens it in the view, with
	 * the goto of the default open command.
	 */
	public void testFollowingLinkToOpenableObjectOpensIt() {
		becomeUser(_reader);
		StructuredTextControl display = displayFollowingLinks(textWith(link(_shown, SHOWN_LABEL)));

		String answer = follow(display, href(_shown));

		assertEquals("no message", answer);
		assertSame(_shown, _topicView.getModel());
	}

	/**
	 * Following a link to an object that the view shows to the reader opens it, also if the reader
	 * may discover, but not read it.
	 */
	public void testFollowingLinkThatTheViewOpensOpensItWithoutReadRight() {
		becomeUser(_reader);
		StructuredTextControl display = displayFollowingLinks(textWith(link(_found, FOUND_LABEL)));

		String answer = follow(display, href(_found));

		assertEquals("no message", answer);
		assertSame(_found, _topicView.getModel());
	}

	/**
	 * The display offers a link exactly where the goto of a click opens the object: the decision of
	 * the display and the goto of the default open command agree for each topic.
	 */
	public void testDisplayAgreesWithTheGoto() {
		becomeUser(_reader);
		GotoHandler gotoHandler = (GotoHandler) CommandHandlerFactory.getInstance().getHandler(GotoHandler.COMMAND);
		for (TLObject topic : List.of(_shown, _found, _navigated)) {
			String label = topic.tValueByName(NAME).toString();
			String html = writeControl(control(field(textWith(link(topic, label)), false)));
			boolean offered = html.contains(idArgument(topic));

			boolean opened;
			try {
				gotoHandler.gotoLayout(_departure, topic, null);
				opened = true;
			} catch (TopLogicSecurityException ex) {
				opened = false;
			}
			assertEquals("Display and goto disagree for " + label + ".", opened, offered);
		}
	}

	/**
	 * A component that names no goto target for a topic, in a layout without a view that is
	 * default for topics, offers no link: a click could not open the topic. The label stays as
	 * text, and a click on a link of an older page gets the message that the object cannot be
	 * opened.
	 */
	public void testNoViewForTheTypeGivesTextAndRefusal() {
		becomeUser(_reader);
		LayoutUtils.setContextComponent(displayContext(), component());
		StructuredTextControl display = control(field(textWith(link(_shown, SHOWN_LABEL)), false));
		String html = writeControl(display);

		assertNotLinked(html, _shown, SHOWN_LABEL);
		assertEquals(notOpenableAnswer(), follow(display, href(_shown)));
	}

	/**
	 * A command that the field gives for the type of the object decides itself whether a click can
	 * open the object. Here it sets the object as model of the component, which needs no view: the
	 * display offers the link, and the click opens the object, although the goto would refuse it.
	 */
	public void testMappedOpenCommandDecidesItself() {
		becomeUser(_reader);
		FormField field = field(textWith(link(_navigated, NAVIGATED_LABEL)), false);
		OpenTLObjectLink.annotateCommandId(field, type -> SetComponentModelCommand.Config.ID);
		StructuredTextControl display = control(field);
		String html = writeControl(display);

		assertLinked(html, _navigated, NAVIGATED_LABEL);
		assertEquals("no message", follow(display, href(_navigated)));
		assertSame(_navigated, _departure.getModel());
	}

	/**
	 * The read-only display offers no link to an object that the view does not show to the reader,
	 * also if the reader may read it: it shows the label as text, without the identity of the
	 * object and without a link to follow.
	 */
	public void testDisplayShowsLabelOfObjectThatTheViewRefusesAsText() {
		becomeUser(_reader);
		String html = writeControl(control(field(textWith(link(_navigated, NAVIGATED_LABEL)), false)));

		assertNotLinked(html, _navigated, NAVIGATED_LABEL);
	}

	/**
	 * The markup of a link in a CDATA section, which the client shows as characters, gives no
	 * identity of an object that the view does not show to the reader either: only its label
	 * stays.
	 */
	public void testLinkThatTheViewRefusesInCdataSectionIsNoLink() {
		becomeUser(_reader);
		String text = "<p>See <![CDATA[>" + link(_navigated, NAVIGATED_LABEL) + "]]> for details.</p>";
		String html = writeControl(control(field(new StructuredText(text), false)));

		assertNotLinked(html, _navigated, NAVIGATED_LABEL);
	}

	/**
	 * The editor keeps the link to an object that the view does not show to the reader, so that
	 * saving the text keeps it.
	 */
	public void testEditorKeepsLinkThatTheViewRefuses() {
		becomeUser(_reader);
		String link = link(_navigated, NAVIGATED_LABEL);
		FormField field = field(textWith(link), true);
		StructuredTextControl editor = control(field);

		String clientText = clientText(writeControl(editor));
		assertTrue(clientText, clientText.contains(">" + NAVIGATED_LABEL + "<"));
		assertTrue(clientText, clientText.contains(idArgument(_navigated)));

		send(editor, clientText);
		assertEquals("<p>See " + link + " for details.</p>", storedSource(field));
	}

	/**
	 * Following a link to an object that the view does not show to the reader, for example from a
	 * page shown before the access rights changed, does not ask for the open command, also if the
	 * reader may read the object. The reader is told that the object cannot be opened.
	 */
	public void testFollowingLinkThatTheViewRefusesIsRefused() {
		becomeUser(_reader);
		StructuredTextControl display = displayFollowingLinks(textWith(link(_navigated, NAVIGATED_LABEL)));

		String answer = follow(display, href(_navigated));

		assertEquals(notOpenableAnswer(), answer);
		assertNull("An object that the view does not show is opened.", _topicView.getModel());
	}

	/**
	 * When the open command refuses to open the object of a link, the reader gets its message.
	 */
	public void testRefusalOfOpenCommandIsTold() {
		becomeUser(_reader);
		FormField field = field(textWith(link(_shown, SHOWN_LABEL)), false);
		OpenTLObjectLink.annotateCommandId(field, type -> RefusingOpenCommand.Config.ID);
		StructuredTextControl display = control(field);
		writeControl(display);

		String answer = follow(display, href(_shown));

		assertTrue(answer, answer.startsWith("error result"));
		assertTrue(answer, answer.contains(REFUSAL));
	}

	/**
	 * Saving the text as the client received it, with an edit beside the placeholder, stores the
	 * hidden link unchanged.
	 */
	public void testSaveKeepsMaskedLink() {
		becomeUser(_reader);
		String link = link(_hidden, HIDDEN_LABEL);
		FormField field = field(textWith(link), true);
		StructuredTextControl editor = control(field);

		send(editor, clientText(writeControl(editor)).replace("for details", "for all details"));

		assertEquals("<p>See " + link + " for all details.</p>", storedSource(field));
	}

	/**
	 * Taking a link back keeps the form of the rest of the text, as the editor stores it.
	 */
	public void testSaveKeepsFormOfText() {
		becomeUser(_reader);
		String link = link(_hidden, HIDDEN_LABEL);
		FormField field = field(textWith(link), true);
		StructuredTextControl editor = control(field);
		String placeholder = placeholders(clientText(writeControl(editor))).get(0);

		send(editor, "<p>A<br />B " + placeholder + " C</p><p>D</p>");

		assertEquals("<p>A<br />B " + link + " C</p><p>D</p>", storedSource(field));
	}

	/**
	 * Deleting the placeholder deletes the hidden link.
	 */
	public void testDeletedPlaceholderDeletesLink() {
		becomeUser(_reader);
		FormField field = field(textWith(link(_hidden, HIDDEN_LABEL)), true);
		StructuredTextControl editor = control(field);

		send(editor, PLACEHOLDER.matcher(clientText(writeControl(editor))).replaceAll(""));

		assertEquals("<p>See  for details.</p>", storedSource(field));
	}

	/**
	 * A placeholder with a token that the editor did not hand out brings in no link.
	 */
	public void testForeignTokenBringsInNoLink() {
		becomeUser(_reader);
		FormField field = field(textWith(link(_hidden, HIDDEN_LABEL)), true);
		StructuredTextControl editor = control(field);
		writeControl(editor);

		send(editor, "<p>See " + placeholder("foreign") + " for details.</p>");

		assertEquals("<p>See  for details.</p>", storedSource(field));
	}

	/**
	 * A link that the client writes by hand to an object the reader may not discover is not saved:
	 * its text stays as plain text.
	 */
	public void testSaveDropsNewLinkToUndiscoverableObject() {
		becomeUser(_reader);
		FormField field = field(new StructuredText("<p>Text</p>"), true);
		StructuredTextControl editor = control(field);
		writeControl(editor);

		send(editor, "<p>Text " + link(_hidden, "forged") + "</p>");

		assertEquals("<p>Text forged</p>", storedSource(field));
	}

	/**
	 * A link that the client writes by hand to an identity without an object is not saved: its text
	 * stays as plain text.
	 */
	public void testSaveDropsNewLinkToNoObject() {
		becomeUser(_reader);
		FormField field = field(new StructuredText("<p>Text</p>"), true);
		StructuredTextControl editor = control(field);
		writeControl(editor);

		send(editor, "<p>Text " + anchor(GONE_HREF, GONE_LABEL) + "</p>");

		assertEquals("<p>Text " + GONE_LABEL + "</p>", storedSource(field));
	}

	/**
	 * A new link to an object the reader may discover is saved as the client wrote it, with a label
	 * of the reader's own.
	 */
	public void testSaveKeepsNewLinkToDiscoverableObject() {
		becomeUser(_reader);
		FormField field = field(new StructuredText("<p>Text</p>"), true);
		StructuredTextControl editor = control(field);
		writeControl(editor);
		String text = "<p>Text " + link(_shown, "other label") + "</p>";

		send(editor, text);

		assertEquals(text, storedSource(field));
	}

	/**
	 * A new link to an object the writer may discover, but not read, is saved: the save needs the
	 * Discover right only. Whether a reader may follow the link is decided by the display.
	 */
	public void testSaveKeepsNewLinkToUnreadableObject() {
		becomeUser(_reader);
		FormField field = field(new StructuredText("<p>Text</p>"), true);
		StructuredTextControl editor = control(field);
		writeControl(editor);
		String text = "<p>Text " + link(_found, "found label") + "</p>";

		send(editor, text);

		assertEquals(text, storedSource(field));
	}

	/**
	 * The save reads the text of the client as the HTML parser reads it: there, the start of a CDATA
	 * section is a comment, and the link after it is a link of the text.
	 */
	public void testSaveReadsCdataStartAsHtml() {
		assertSavedWithoutLink("<p><![CDATA[x>" + link(_hidden, "f") + "]]></p>");
	}

	/**
	 * The save reads the text of the client as the HTML parser reads it: there, a style element ends
	 * at its first end tag, also within a comment.
	 */
	public void testSaveReadsCommentInStyleAsHtml() {
		assertSavedWithoutLink("<p><style><!--</style>" + link(_hidden, "f") + "--></style></p>");
	}

	/**
	 * The save reads the text of the client as the HTML parser reads it: there, a script element
	 * ends at its first end tag, also within a comment.
	 */
	public void testSaveReadsCommentInScriptAsHtml() {
		assertSavedWithoutLink(
			"<p><script type=\"text/tlscript\"><!--</script>" + link(_hidden, "f") + "--></script></p>");
	}

	/**
	 * A link to an object the reader may not discover is not stored where it follows
	 * <code>&lt;!--&gt;</code>: the HTML parser and the XML parser both read this as a whole
	 * comment, so the link is checked.
	 */
	public void testSaveStoresNoLinkAfterShortComment() {
		assertSavedWithoutLink("<p><!-->" + link(_hidden, "f") + "--></p>");
	}

	/**
	 * A link to an object the reader may not discover is not stored where it stands in a processing
	 * instruction: the link check removes it, as the HTML parser reads the instruction as a comment.
	 */
	public void testSaveStoresNoLinkInProcessingInstruction() {
		assertSavedWithoutLink("<p><?x > " + link(_hidden, "f") + " ?></p>");
	}

	/**
	 * A text in the form the editor stores it keeps this form when it is saved: text with
	 * character references and a non-breaking space, a table, a style element, a TL-Script element
	 * and a link to an object the reader may discover.
	 */
	public void testSaveKeepsFormOfEditorText() {
		becomeUser(_reader);
		FormField field = field(new StructuredText("<p>Text</p>"), true);
		StructuredTextControl editor = control(field);
		writeControl(editor);
		String text = "<p>A&#xa0;B &amp; C &lt;D&gt;<br />E</p>"
			+ "<table><tbody><tr><td>x</td><td colspan=\"2\">y</td></tr></tbody></table>"
			+ "<style>p &gt; b { color: red; }</style>"
			+ "<script type=\"text/tlscript\">$x.get(`a`) &amp;&amp; 1 &lt; 2</script>"
			+ "<p>" + link(_shown, SHOWN_LABEL) + "</p>";

		send(editor, text);

		assertEquals(text, storedSource(field));
	}

	/**
	 * Saves the given text of the client as {@link #_reader} and asserts that the HTML parser finds
	 * no link to {@link #_hidden} in the stored text.
	 *
	 * <p>
	 * The safety check may refuse the text as a whole; then the field keeps its former text.
	 * </p>
	 */
	private void assertSavedWithoutLink(String text) {
		becomeUser(_reader);
		String former = "<p>Text</p>";
		FormField field = field(new StructuredText(former), true);
		StructuredTextControl editor = control(field);
		writeControl(editor);

		try {
			send(editor, text);
		} catch (I18NRuntimeException ex) {
			assertEquals(former, storedSource(field));
		}

		String stored = storedSource(field);
		for (Element link : Jsoup.parseBodyFragment(stored).select("a")) {
			assertFalse(stored, link.attr("href").contains(idArgument(_hidden)));
		}
	}

	/**
	 * An editor of a value that is no attribute of an object forgets its tokens when the server
	 * sets another value: a token of the former value brings in no link.
	 */
	public void testTokenOfFormerValueBringsInNoLink() {
		becomeUser(_reader);
		FormField field = field(textWith(link(_hidden, HIDDEN_LABEL)), true);
		StructuredTextControl editor = control(field);
		String formerText = clientText(writeControl(editor));

		field.setValue(new StructuredText("<p>Another text.</p>"));
		send(editor, formerText);

		assertEquals("<p>See  for details.</p>", storedSource(field));
	}

	/**
	 * Asserts that the given output, read as the browser reads it, has no image.
	 */
	private static void assertNoImage(String output) {
		assertEquals("The output builds an image: " + output, 0, Jsoup.parse(output).select("img").size());
	}

	/**
	 * The output of the given control, also if writing it logs a warning, for example the refusal
	 * of a text by the HTML check, which {@link #writeControl(com.top_logic.layout.Control)} does
	 * not accept.
	 */
	private String writeAcceptingWarnings(StructuredTextControl control) {
		StringWriter buffer = new StringWriter();
		try {
			control.write(displayContext(), new TagWriter(buffer));
		} catch (IOException ex) {
			throw new AssertionError(ex);
		}
		return buffer.toString();
	}

	/**
	 * Asserts that the display and the editor of the given stored text give the reader neither the
	 * label nor the identity of {@link #_hidden}.
	 */
	private void assertMaskedInDisplayAndEditor(String text) {
		becomeUser(_reader);
		assertMasked(writeControl(control(field(new StructuredText(text), false))), _hidden, HIDDEN_LABEL);
		assertMasked(writeControl(control(field(new StructuredText(text), true))), _hidden, HIDDEN_LABEL);
	}

	/**
	 * Asserts that the given output holds no label, no identity and no type icon of the given
	 * object, but the placeholder of a masked element.
	 */
	private static void assertMasked(String output, TLObject hidden, String label) {
		assertFalse("The client receives the label of an object the reader may not discover: " + output,
			output.contains(label));
		assertFalse("The client receives the identity of an object the reader may not discover: " + output,
			output.contains(idArgument(hidden)));
		assertFalse("The client receives the type icon of an object the reader may not discover: " + output,
			output.contains(TYPE_ICON));
		assertTrue("The client receives no placeholder for the masked object: " + output,
			output.contains(MaskedValues.placeholder()));
	}

	/**
	 * Asserts that the given output holds neither the label nor the identity of {@link #_hidden}.
	 */
	private void assertNoTraceOfHidden(String output) {
		assertFalse("The client receives the label of an object the reader may not discover: " + output,
			output.contains(HIDDEN_LABEL));
		assertFalse("The client receives the identity of an object the reader may not discover: " + output,
			output.contains(idArgument(_hidden)));
	}

	/**
	 * Asserts that the given output of a display holds a link to the given object, with its label
	 * and the icon of its type.
	 */
	private static void assertLinked(String output, TLObject object, String label) {
		assertTrue("The display does not show the label of the link: " + output,
			output.contains(">" + label + "<"));
		assertTrue("The display gives no link to an object that the view shows: " + output,
			output.contains(idArgument(object)));
		assertTrue("The display gives no type icon of an object that the view shows: " + output,
			output.contains(TYPE_ICON));
	}

	/**
	 * Asserts that the given output of a display holds the label of the given object as text, but
	 * no identity of it and no link to it.
	 */
	private static void assertNotLinked(String output, TLObject object, String label) {
		assertTrue("The display does not show the label of an object the reader may discover: " + output,
			output.contains(label));
		assertFalse("The display gives the identity of an object that the view does not show: " + output,
			output.contains(idArgument(object)));
		assertFalse("The display offers a link to an object that the view does not show: " + output,
			output.contains("class=\"" + TLObjectLinkUtil.TL_OBJECT + "\""));
		assertFalse("The display masks an object the reader may discover: " + output,
			output.contains(MaskedValues.placeholder()));
	}

	/**
	 * A written display of the given text whose links are opened with the default open command,
	 * which shows the object with the goto.
	 */
	private StructuredTextControl displayFollowingLinks(StructuredText text) {
		StructuredTextControl display = control(field(text, false));
		writeControl(display);
		return display;
	}

	/** The answer to a click on a link whose object the open command cannot open. */
	private static String notOpenableAnswer() {
		return "error: " + Resources.getInstance().getString(
			com.top_logic.layout.wysiwyg.ui.I18NConstants.ERROR_LINKED_OBJECT_NOT_OPENABLE);
	}

	/**
	 * What the user is told when following the link with the given destination in the given
	 * control.
	 */
	private String follow(StructuredTextControl control, String href) {
		try {
			HandlerResult result =
				executeControlCommand(control, OpenTLObjectLink.COMMAND_ID, Map.of("object", href));
			return result.isSuccess() ? "no message" : "error result: " + result.getEncodedErrors();
		} catch (TopLogicException ex) {
			return "error: " + Resources.getInstance().getString(ex.getErrorKey());
		}
	}

	/** Sends the given text as the client does after an edit. */
	private void send(StructuredTextControl editor, String html) {
		executeControlCommand(editor, CMD_VALUE_CHANGED, Collections.singletonMap("value", html));
	}

	/** The text that the given output of an editor gives the client editor. */
	private static String clientText(String output) {
		Matcher matcher = EDITOR_CONTENT.matcher(output);
		assertTrue(output, matcher.find());
		return matcher.group(1);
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

	/** A placeholder of a masked object link with the given token, as the client writes it. */
	private static String placeholder(String token) {
		return "<span data-masked=\"" + token + "\">" + MaskedValues.placeholder() + "</span>";
	}

	/** The source of the text the given field holds. */
	private static String storedSource(FormField field) {
		return ((StructuredText) field.getValue()).getSourceCode();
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

	/** The start tag of an object link to the given object, without its closing bracket. */
	private static String startTag(TLObject object) {
		return "<a class=\"" + TLObjectLinkUtil.TL_OBJECT + "\" href=\"" + href(object).replace("&", "&amp;") + "\"";
	}

	/** An object link to the given destination, as the editor stores it for a link. */
	private static String anchor(String href, String label) {
		return "<a class=\"" + TLObjectLinkUtil.TL_OBJECT + "\" href=\"" + href.replace("&", "&amp;") + "\">" + label
			+ "</a>";
	}

	private static StructuredText textWith(String link) {
		return new StructuredText("<p>See " + link + " for details.</p>");
	}

	/** A field of a form of the displayed component holding the given text. */
	private FormField field(StructuredText text, boolean editable) {
		FormField result = StructuredTextFieldFactory.create("text", text);
		result.setImmutable(!editable);
		new FormContext(component()).addMember(result);
		return result;
	}

	/** The component that displays the controls of the test. */
	private LayoutComponent component() {
		return ((ControlSupport) displayContext().getExecutionScope()).getComponent();
	}

	private static StructuredTextControl control(FormField field) {
		return new StructuredTextControl(field);
	}

	/**
	 * Switches the person whose access rights are checked for the rest of the test body.
	 */
	private static void becomeUser(Person person) {
		TLContextManager.getSubSession().setPerson(person);
	}

	/** A topic with the given name; its reader is set by the test. */
	private static TLObject newTopic(String name) {
		TLClass type = (TLClass) TLModelUtil.findType(TOPIC);
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type);
			result.tUpdateByName(NAME, name);
			tx.commit();
			return result;
		}
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * The suite installing the test model with its access rights, and starting the services that
	 * decide about the access rights, build and resolve the links to the objects, and give the
	 * tokens of masked links.
	 */
	public static Test suite() {
		Test services = ServiceTestSetup.createSetup(TestStructuredTextControlMasking.class,
			ModelService.Module.INSTANCE,
			PersonManager.Module.INSTANCE,
			AccessManager.Module.INSTANCE,
			TLSecurityDeviceManager.Module.INSTANCE,
			InitialRolesManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE,
			BookmarkService.Module.INSTANCE,
			BoundCheckerService.Module.INSTANCE,
			TypeIndex.Module.INSTANCE,
			ThemeFactory.Module.INSTANCE,
			SecureRandomService.Module.INSTANCE,
			StructuredTextConfigService.Module.INSTANCE);
		String configFile =
			CustomPropertiesDecorator.createFileName(TestStructuredTextControlMasking.class, CONFIG_FILE);
		return TLTestSetup.createTLTestSetup(
			TestUtils.doNotMerge(new CustomPropertiesSetup(TestControl.suite(services), configFile, true)));
	}

	/**
	 * Open command that refuses every object, as a view refuses an object that the user may not
	 * see in it.
	 */
	public static class RefusingOpenCommand extends AbstractCommandHandler {

		/** Configuration of {@link RefusingOpenCommand}. */
		public interface Config extends AbstractCommandHandler.Config {

			/** The command id. */
			String ID = "testStructuredTextRefusingOpen";

			@Override
			@StringDefault(ID)
			String getId();

			@Override
			@StringDefault(CommandHandlerFactory.INTERNAL_GROUP)
			String getClique();
		}

		/** Creates a {@link RefusingOpenCommand} from configuration. */
		public RefusingOpenCommand(InstantiationContext context, Config config) {
			super(context, config);
		}

		@Override
		public HandlerResult handleCommand(DisplayContext context, LayoutComponent component, Object model,
				Map<String, Object> arguments) {
			return HandlerResult.error(ResKey.text(REFUSAL));
		}
	}

}
