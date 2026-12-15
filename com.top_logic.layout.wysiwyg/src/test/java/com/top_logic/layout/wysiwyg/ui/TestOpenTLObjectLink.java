/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.wysiwyg.ui;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.TestControl;

import com.top_logic.basic.html.SafeHTML;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.ResPrefix;
import com.top_logic.layout.basic.component.ControlSupport;
import com.top_logic.layout.form.model.FormContext;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.StringField;
import com.top_logic.layout.structure.BrowserWindowControl;
import com.top_logic.mig.html.layout.LayoutUtils;
import com.top_logic.mig.html.layout.MainLayout;
import com.top_logic.model.TLModule;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.CommandHandler;
import com.top_logic.tool.boundsec.CommandHandlerFactory;
import com.top_logic.tool.boundsec.commandhandlers.BookmarkService;
import com.top_logic.tool.boundsec.commandhandlers.SetComponentModelCommand;

/**
 * Test for {@link OpenTLObjectLink}.
 *
 * <p>
 * The section of an object link is a value of the stored text: everybody who may write the text
 * chooses it. The command sends it back to the browser of the reader who follows the link, as the
 * argument of a JavaScript call. The tests read this call from the response as the browser reads
 * it.
 * </p>
 */
public class TestOpenTLObjectLink extends TestControl {

	/** The JavaScript function that jumps to the section. */
	private static final String GOTO = "services.wysiwyg.StructuredText.goto";

	private MainLayout _mainLayout;

	private StructuredTextControl _control;

	private String _link;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		StringField field = FormFactory.newStringField("text");
		FormContext form = new FormContext("form", ResPrefix.forTest("form"));
		form.addMember(field);
		// The command jumps to the section only after the object is opened. The test has no view
		// that the user may open the object in, so the object becomes the model of the component.
		OpenTLObjectLink.annotateCommandId(field, type -> SetComponentModelCommand.Config.ID);
		_control = new StructuredTextControl(field);
		writeControl(_control);

		_mainLayout = ((ControlSupport) displayContext().getExecutionScope()).getComponent().getMainLayout();
		// Opens the linked object from the main layout: the other components of the test layout are
		// not resolved and cannot search a view for an object.
		LayoutUtils.setContextComponent(displayContext(), _mainLayout);
		// Renders the window of the main layout, which receives the client actions of a command.
		((BrowserWindowControl) _mainLayout.getWindowScope()).write(displayContext(), new TagWriter());

		// A link can lead to each persistent object, the model of the test has this one.
		TLModule linkedObject = TLModelUtil.findModule("tl.core");
		_link = TLObjectLinkUtil.getLinkDestination(linkedObject, null);
	}

	@Override
	protected void tearDown() throws Exception {
		_mainLayout = null;
		_control = null;
		_link = null;
		super.tearDown();
	}

	/**
	 * A section that closes the string literal and adds own code stays one string for the browser.
	 */
	public void testSectionStaysInsideTheString() throws Exception {
		assertGotoSection("x');next();//");
		assertGotoSection("x\");next();//");
		assertGotoSection("x\\');next();//");
		assertGotoSection("x\n');next();//");
		assertGotoSection("x\r\u2028\u2029');next();//");
		assertGotoSection("x</script><script>next()</script>");
	}

	/**
	 * A plain section gives the same call as without the quoting.
	 */
	public void testPlainSection() throws Exception {
		assertEquals(GOTO + "('chapter-1');", followLink("chapter-1"));
	}

	/**
	 * A command that the field gives for the type needs the component that shows the link. Without
	 * a component, the click cannot open the object, and the decision does not fail.
	 */
	public void testMappedCommandWithoutComponentCannotOpen() {
		CommandHandler command = CommandHandlerFactory.getInstance().getHandler(SetComponentModelCommand.Config.ID);
		assertNotNull(command);
		assertFalse(OpenTLObjectLink.canOpen(command, null, TLModelUtil.findModule("tl.core")));
	}

	private void assertGotoSection(String section) throws Exception {
		assertEquals(Collections.singletonList(section), ClientScripts.stringArguments(followLink(section), GOTO));
	}

	/**
	 * Follows the object link with the given section and gives the JavaScript call that jumps to
	 * the section, as the browser receives it.
	 */
	private String followLink(String section) throws Exception {
		Map<String, Object> arguments = new HashMap<>();
		arguments.put("object", _link);
		arguments.put("section", section);
		executeControlCommand(_control, OpenTLObjectLink.COMMAND_ID, arguments);

		List<String> gotoCalls = ClientScripts.calls(displayContext(), _mainLayout, GOTO);
		assertEquals("Number of jumps to a section: " + gotoCalls, 1, gotoCalls.size());
		return gotoCalls.get(0);
	}

	/**
	 * The suite starting the services that build and resolve the links to the objects.
	 */
	public static Test suite() {
		return suite(ServiceTestSetup.createSetup(TestOpenTLObjectLink.class,
			StructuredTextConfigService.Module.INSTANCE,
			BookmarkService.Module.INSTANCE,
			SafeHTML.Module.INSTANCE));
	}

}
