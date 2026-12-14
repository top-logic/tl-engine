/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.graphic.flow.server.control;

import static com.top_logic.graphic.flow.server.scripting.I18NConstants.*;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.Test;

import jakarta.servlet.http.HttpServletResponse;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.knowledge.wrap.person.TestPerson;
import test.com.top_logic.model.search.providers.AbstractDropSecurityTest;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.graphic.flow.callback.DiagramHandler;
import com.top_logic.graphic.flow.data.Box;
import com.top_logic.graphic.flow.data.Diagram;
import com.top_logic.graphic.flow.data.HorizontalLayout;
import com.top_logic.graphic.flow.data.Widget;
import com.top_logic.graphic.flow.server.script.FlowFactory;
import com.top_logic.graphic.flow.server.ui.FlowChartBuilder;
import com.top_logic.graphic.flow.server.ui.FlowChartComponent;
import com.top_logic.graphic.flow.server.ui.ScriptFlowChartBuilder.Config.HandlerDefinition;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.internal.SubsessionHandler;
import com.top_logic.layout.internal.WindowId;
import com.top_logic.layout.scripting.action.ApplicationAction;
import com.top_logic.layout.scripting.action.RecordingFailedAction;
import com.top_logic.layout.scripting.recorder.ScriptingRecorder;
import com.top_logic.layout.scripting.recorder.ScriptingRecorder.Event;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.scripting.recorder.ref.ValueNamingSchemeRegistry;
import com.top_logic.layout.scripting.runtime.ActionContext;
import com.top_logic.layout.scripting.runtime.LiveActionContext;
import com.top_logic.layout.scripting.runtime.action.ApplicationActionOp;
import com.top_logic.layout.scripting.runtime.action.ApplicationAssertion;
import com.top_logic.layout.table.model.TableConfigurationFactory;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.mig.html.layout.LayoutUtils;
import com.top_logic.mig.html.layout.MainLayout;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientModelFactory;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Base class for tests of recording and replaying interactions with the elements of a flow chart.
 * 
 * <p>
 * The layout file of the concrete test must define a {@link FlowChartComponent} with a
 * {@link TestBuilder}.
 * </p>
 */
@SuppressWarnings("javadoc")
public abstract class AbstractFlowChartRecordingTest extends AbstractDropSecurityTest<FlowChartComponent> {

	private static final String CONFIG_FILE = "AbstractFlowChartRecordingTest.xml";

	private static final String NODE_TYPE = "AbstractFlowChartRecordingTest:Node";

	/** Creates the contents of the displayed diagram. */
	static Supplier<Box> _content;

	/** The relevant elements of the displayed diagram in the order of their creation. */
	private final List<Widget> _elements = new ArrayList<>();

	private final List<ApplicationAction> _events = new ArrayList<>();

	/** Provides the actions recorded since its creation. */
	private Iterator<Event> _newEvents;

	@Override
	protected void setUp() throws Exception {
		_content = AbstractFlowChartRecordingTest::empty;
		super.setUp();
		_newEvents = ScriptingRecorder.getInstance().getEventPointer();
		_component.getMainLayout().addComponent(_component.getParent());
		((SubsessionHandler) _component.getMainLayout().getLayoutContext()).enableUpdate(true);

		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			DynamicModelService.extendModel(new AssertProtocol(), ModelService.getApplicationModel(),
				ModelService.getInstance().getFactory(),
				ClassRelativeBinaryContent.withSuffix(AbstractFlowChartRecordingTest.class, "model.xml"));
			tx.commit();
		}
	}

	@Override
	protected TLObject newTarget(String name) {
		return TestPerson.createPerson("flowChart_" + name);
	}

	protected static Box empty() {
		return FlowFactory.empty(0, 0, null, null);
	}

	protected static Box row(Box... boxes) {
		HorizontalLayout result = HorizontalLayout.create();
		for (Box box : boxes) {
			result.addContent(box);
		}
		return result;
	}

	/** Makes the given element accessible through {@link #element(int)}. */
	protected final Box register(Box element) {
		_elements.add(element);
		return element;
	}

	/** The {@link #register(Box) registered} element of the displayed diagram. */
	protected final Widget element(int index) {
		return _elements.get(index);
	}

	protected final TestBuilder builder() {
		return (TestBuilder) _component.getBuilder();
	}

	/** Creates a transient object. */
	protected static TLObject node(String name, TLObject target) {
		TLObject result = TransientModelFactory
			.createTransientObject((TLClass) TLModelUtil.resolveQualifiedName(NODE_TYPE));
		result.tUpdateByName("name", name);
		result.tUpdateByName("target", target);
		return result;
	}

	protected final void display(Supplier<Box> content) {
		MainLayout mainLayout = _component.getMainLayout();
		mainLayout.setVisible(true);
		// The test runs in a user context that does not inherit the layout of the setup.
		TLContextManager.initLayoutContext(TLContextManager.getSubSession(),
			new SubsessionHandler(new ContentHandlersRegistry(), new WindowId("test"), null, null) {
				@Override
				public MainLayout getMainLayout() {
					return mainLayout;
				}
			});
		LayoutUtils.setContextComponent(DefaultDisplayContext.getDisplayContext(), mainLayout);
		_component.getParent().setVisible(true);
		_content = content;
		rebuild();
	}

	/** Displays a new diagram with the same contents. */
	protected final void rebuild() {
		_elements.clear();
		Diagram before = (Diagram) _component.diagramChannel().get();
		_component.invalidate();
		_component.validateModel(DefaultDisplayContext.getDisplayContext());
		assertNotSame(before, _component.diagramChannel().get());
	}

	protected final DiagramControl control() {
		return (DiagramControl) _component.getRenderingControl();
	}

	/**
	 * Sends the diagram to the client.
	 * 
	 * @param type
	 *        The name of an element type.
	 * @param index
	 *        The index of an element among all elements of the given type.
	 * @return The identifier of the element on the client.
	 */
	protected final int renderedId(String type, int index) throws Exception {
		StringWriter content = new StringWriter();
		PrintWriter out = new PrintWriter(content);
		HttpServletResponse response = (HttpServletResponse) Proxy.newProxyInstance(getClass().getClassLoader(),
			new Class<?>[] { HttpServletResponse.class },
			(proxy, method, args) -> method.getName().equals("getWriter") ? out : null);
		control().handleContent(new DummyDisplayContext() {
			@Override
			public HttpServletResponse asResponse() {
				return response;
			}
		}, null, null);
		out.flush();

		Matcher matcher = Pattern.compile("\"" + type + "\"\\s*,\\s*(\\d+)").matcher(content.toString());
		for (int n = 0; n <= index; n++) {
			assertTrue(content.toString(), matcher.find());
		}
		return Integer.parseInt(matcher.group(1));
	}

	/** Performs the given interaction with active recorder. */
	protected final void recording(Runnable interaction) {
		ScriptingRecorder.getInstance().setRecordingActive(true);
		ScriptingRecorder.enableFollowUpAction();
		try {
			interaction.run();
		} finally {
			ScriptingRecorder.getInstance().setRecordingActive(false);
		}
	}

	/**
	 * Performs the given interaction with active recorder.
	 * 
	 * @return The recorded action, <code>null</code> if nothing was recorded.
	 */
	protected final ApplicationAction record(Runnable interaction) {
		int before = events().size();
		recording(interaction);
		return events().size() == before ? null : lastAction();
	}

	protected final ApplicationAction lastAction() {
		List<ApplicationAction> events = events();
		return events.get(events.size() - 1);
	}

	/** All actions recorded in the current test. */
	protected final List<ApplicationAction> events() {
		while (_newEvents.hasNext()) {
			_events.add(_newEvents.next().getAction());
		}
		return _events;
	}

	protected static void assertFailed(ApplicationAction action, String reason) {
		String message = ((RecordingFailedAction) action).getMessage();
		assertTrue(message, message.contains(reason));
	}

	/** Replays the given action after storing it in a script and loading it again. */
	protected void replay(ApplicationAction action) {
		ApplicationAction loaded;
		try {
			loaded = (ApplicationAction) TypedConfiguration.fromString(TypedConfiguration.toString(action));
		} catch (Exception ex) {
			throw fail("Cannot load recorded action.", ex);
		}
		ApplicationActionOp<?> op =
			(ApplicationActionOp<?>) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(loaded);
		ActionContext context =
			new LiveActionContext(null, _component.getMainLayout(), DefaultDisplayContext.getDisplayContext());
		op.process(context, null);
	}

	protected final void assertNotDisplayed(ApplicationAction action) {
		try {
			replay(action);
		} catch (ApplicationAssertion ex) {
			// The assertion is reported in the language of the user.
			String expected = Resources.getInstance()
				.getString(ERROR_ELEMENT_NOT_DISPLAYED__COMPONENT_ELEMENT.fill(_component.getName(), ""));
			assertTrue(ex.getMessage(), ex.getMessage().contains(expected));
			return;
		}
		fail("Replay must fail.");
	}

	/**
	 * {@link FlowChartBuilder} displaying {@link AbstractFlowChartRecordingTest#_content}.
	 */
	public static class TestBuilder extends AbstractConfiguredInstance<TestBuilder.Config>
			implements FlowChartBuilder {

		public interface Config extends PolymorphicConfiguration<TestBuilder> {

			@Name("handlers")
			@EntryTag("handler")
			@Key(HandlerDefinition.NAME_ATTRIBUTE)
			Map<String, HandlerDefinition<? extends DiagramHandler>> getHandlers();

		}

		private final Map<String, DiagramHandler> _handlers;

		public TestBuilder(InstantiationContext context, Config config) {
			super(context, config);
			_handlers = TypedConfiguration.getInstanceMap(context, config.getHandlers());
		}

		DiagramHandler handler(String name) {
			return _handlers.get(name);
		}

		@Override
		public boolean supportsModel(Object model, LayoutComponent component) {
			return true;
		}

		@Override
		public Diagram getModel(Object businessModel, LayoutComponent component) {
			return Diagram.create().setRoot(_content.get());
		}
	}

	protected static Test recordingSuite(Class<? extends AbstractFlowChartRecordingTest> testClass) {
		return suite(testClass, CONFIG_FILE,
			ModelResolver.Module.INSTANCE,
			ValueNamingSchemeRegistry.Module.INSTANCE,
			ScriptingRecorder.Module.INSTANCE,
			TableConfigurationFactory.Module.INSTANCE);
	}

}
