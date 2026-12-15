/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.Collections;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.model.CommittedModelChanges.ScopedReactContext;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.TooltipContent;
import com.top_logic.layout.react.control.ReactValueColor;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.TextElement;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLObject;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;

/**
 * Tests the {@link TextElement.Config#getValue() value expression} of a {@code <text>}: the text
 * and its color are computed from the object on the input channel, while the tooltip still sees
 * that object, and both follow the changes committed to the object.
 *
 * <p>
 * The order of the test model (<code>TestViewTextValue.model.xml</code>) has a phase computed from
 * its {@link #FINISHED} flag, a classifier with a color, and a {@link #STEP} the tooltip explains
 * the phase with. The changes are committed to the knowledge base and delivered by a
 * {@link GlobalModelEventForwarder}, the {@link com.top_logic.model.listen.ModelScope} of the
 * window the control is displayed in.
 * </p>
 */
public class TestTextElementValue extends AbstractModelAccessTest {

	/** The module of the test model. */
	private static final String TEXT_VALUE_MODULE = "TestViewTextValue";

	/** The displayed type. */
	private static final String ORDER = TEXT_VALUE_MODULE + TLModelUtil.QUALIFIED_NAME_SEPARATOR + "Order";

	/** The enumeration of the phases of an order. */
	private static final String PHASE = TEXT_VALUE_MODULE + TLModelUtil.QUALIFIED_NAME_SEPARATOR + "Phase";

	/** The attribute of an order the phase is computed from. */
	private static final String FINISHED = "finished";

	/** The attribute of an order the tooltip shows. */
	private static final String STEP = "step";

	/** The phase of an order that is not finished. */
	private static final String RUNNING = "running";

	/** The phase of a finished order. */
	private static final String DONE = "done";

	/** The tag a text is read from. */
	private static final String TEXT = "text";

	/** The channel the displayed order is held on. */
	private static final String CHANNEL = "order";

	/** The key the client asks a text for its tooltip with. */
	private static final String TOOLTIP_KEY = "tooltip";

	/** The attributes of a text showing the phase of the order and explaining it by its step. */
	private static final String PHASE_TEXT = "appearance='pill' input='order as o'"
		+ " value=\"if($o.get(`" + ORDER + "#" + FINISHED + "`), `" + PHASE + "#" + DONE + "`, `" + PHASE + "#"
		+ RUNNING + "`)\""
		+ " tooltip=\"$o.get(`" + ORDER + "#" + STEP + "`)\"";

	private GlobalModelEventForwarder _scope;

	private DefaultViewChannel _channel;

	private ViewContext _context;

	private TLObject _order;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_scope = CommittedModelChanges.modelScope();
		_channel = new DefaultViewChannel(CHANNEL);
		_context = new DefaultViewContext(new ScopedReactContext(_scope));
		_context.registerChannel(CHANNEL, _channel);

		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLClass type = (TLClass) TLModelUtil.findType(model(), ORDER);
			_order = DynamicModelService.getFactoryFor(TEXT_VALUE_MODULE).createObject(type);
			_order.tUpdateByName(FINISHED, Boolean.FALSE);
			_order.tUpdateByName(STEP, "Picking");
			tx.commit();
		}
		_scope.synthesizeModelEvents();
		_channel.set(_order);
	}

	@Override
	protected void tearDown() throws Exception {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_order.tDelete();
			tx.commit();
		}
		_order = null;
		_context = null;
		_channel = null;
		_scope = null;
		super.tearDown();
	}

	/**
	 * The tests are about the display, not about the access rights.
	 */
	@Override
	protected boolean checksSecurity() {
		return false;
	}

	/**
	 * The text and its color are those of the classifier computed by the value expression, the
	 * tooltip is computed from the object on the channel.
	 */
	public void testValueComputesTheDisplay() throws Exception {
		ReactTextControl control = attachedControl(PHASE_TEXT);

		assertEquals("The text is the label of the computed phase.", label(phase(RUNNING)), control.getText());
		assertEquals("The pill is drawn in the color of the computed phase.",
			ValueColor.WARNING.getExternalName(), displayedColor(control));
		assertEquals("The tooltip is computed from the order, not from the phase.", "Picking", tooltip(control));
	}

	/**
	 * A committed change of an attribute the tooltip reads recomputes the tooltip; the phase
	 * computed by the value expression stays as it was.
	 */
	public void testCommittedChangeRecomputesTheTooltip() throws Exception {
		ReactTextControl control = attachedControl(PHASE_TEXT);

		commit(STEP, "Packing");

		assertEquals("The tooltip follows the step stored on the order.", "Packing", tooltip(control));
		assertEquals("The phase did not change.", label(phase(RUNNING)), control.getText());
		assertEquals("The color did not change.", ValueColor.WARNING.getExternalName(), displayedColor(control));
	}

	/**
	 * A committed change of an attribute the value expression reads recomputes the text and its
	 * color.
	 */
	public void testCommittedChangeRecomputesTheValue() throws Exception {
		ReactTextControl control = attachedControl(PHASE_TEXT);

		commit(FINISHED, Boolean.TRUE);

		assertEquals("The text follows the phase computed from the stored flag.", label(phase(DONE)),
			control.getText());
		assertEquals("The color follows the phase computed from the stored flag.",
			ValueColor.SUCCESS.getExternalName(), displayedColor(control));
		assertEquals("The tooltip still explains the phase from the order.", "Picking", tooltip(control));
	}

	/**
	 * Without a value expression, the object on the channel is displayed itself.
	 */
	public void testWithoutValueTheInputIsDisplayed() throws Exception {
		ReactTextControl control = attachedControl("input='order'");

		assertEquals("The text is the label of the order.", label(_order), control.getText());
		assertNull("The order has no color.", displayedColor(control));
	}

	/**
	 * Without an input channel, the value expression is a constant displayed in place of a label.
	 */
	public void testConstantValue() throws Exception {
		ReactTextControl control = attachedControl("label='ignored' value=\"`" + PHASE + "#" + DONE + "`\"");

		assertEquals(label(phase(DONE)), control.getText());
		assertEquals(ValueColor.SUCCESS.getExternalName(), displayedColor(control));
	}

	/**
	 * Commits the given value of the given attribute of the displayed order and delivers the change
	 * to the window.
	 */
	private void commit(String attribute, Object value) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_order.tUpdateByName(attribute, value);
			tx.commit();
		}
		_scope.synthesizeModelEvents();
	}

	private static TLClassifier phase(String name) {
		return ((TLEnumeration) TLModelUtil.findType(model(), PHASE)).getClassifier(name);
	}

	private static String label(Object value) {
		String result = MetaLabelProvider.INSTANCE.getLabel(value);
		return result == null ? "" : result;
	}

	private static String tooltip(ReactTextControl control) {
		TooltipContent content = control.getTooltipContent(TOOLTIP_KEY);
		assertNotNull("The text has a tooltip.", content);
		return content.getHtml();
	}

	/**
	 * The color role the given control displays its text with, as the client receives it.
	 */
	private static String displayedColor(ReactTextControl control) {
		String json = control.stateAsJSON();
		try {
			return (String) ((Map<?, ?>) JSON.fromString(json)).get(ReactValueColor.ROLE);
		} catch (JSON.ParseException ex) {
			throw new AssertionError("Not the JSON state of a control: " + json, ex);
		}
	}

	/**
	 * The control of a {@code <text>} with the given attributes, attached as a displayed control
	 * is.
	 */
	private ReactTextControl attachedControl(String attributes) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestTextElementValue.class);
		ConfigurationReader reader = new ConfigurationReader(context, Collections.singletonMap(TEXT,
			TypedConfiguration.getConfigurationDescriptor(TextElement.Config.class)));
		reader.setSource(CharacterContents.newContent("<" + TEXT + " " + attributes + "/>"));
		TextElement.Config config = (TextElement.Config) reader.read();
		TextElement element = (TextElement) context.getInstance(config);
		context.checkErrors();
		ReactTextControl result = (ReactTextControl) element.createControl(_context);
		result.attach();
		return result;
	}

	/**
	 * The test suite, starting the services compiling the expressions and labeling the values.
	 */
	public static Test suite() {
		return suiteWith(TestTextElementValue.class, TypeIndex.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE, SearchBuilder.Module.INSTANCE);
	}

}
