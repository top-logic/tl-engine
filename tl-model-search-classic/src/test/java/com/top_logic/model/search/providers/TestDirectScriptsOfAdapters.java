/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.providers;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.io.StringWriter;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.Protocol;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.config.script.ScriptImplementations;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.instance.annotation.TLInstanceResolver;
import com.top_logic.model.instance.importer.resolver.InstanceResolver;
import com.top_logic.tool.boundsec.CommandHandler;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.execution.ExecutabilityCheck;
import com.top_logic.tool.execution.ExecutabilityRule;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.tool.execution.service.ApprovalContext;
import com.top_logic.tool.execution.service.ConfiguredApprovalRule;
import com.top_logic.basic.config.ConfigurationWriter;
import com.top_logic.tool.execution.RuleReference;
import com.top_logic.layout.Flavor;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.channel.linking.Provider;
import com.top_logic.layout.component.ListSelectionProvider;
import com.top_logic.layout.component.model.ModelProvider;
import com.top_logic.layout.form.component.SelectorComponent;
import com.top_logic.layout.provider.icon.IconProvider;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModule;
import com.top_logic.model.annotate.AttributeValueListener;
import com.top_logic.model.annotate.TLChangeHandler;
import com.top_logic.model.annotate.TLChangeHandlers;
import com.top_logic.model.annotate.TLValueListeners;
import com.top_logic.model.annotate.TLValueNormalizer;
import com.top_logic.model.annotate.ui.TLDynamicIcon;
import com.top_logic.model.annotate.util.ValueNormalizer;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.search.script.ScriptImplementation;
import com.top_logic.model.search.script.WithScriptSecurity;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Test case for the TL-Scripts configured directly at the properties of {@link ModelProvider},
 * {@link TLChangeHandler}, {@link ValueNormalizer}, {@link ListSelectionProvider},
 * {@link AttributeValueListener} and {@link IconProvider}.
 *
 * <p>
 * Each script is compared with the script adapter of the interface, which receives its arguments
 * in another order.
 * </p>
 */
@SuppressWarnings({ "javadoc", "deprecation" })
public class TestDirectScriptsOfAdapters extends AbstractSearchExpressionTest {

	private static final String MODEL_TAG = "model";

	private static final String HANDLERS_TAG = "change-handlers";

	private static final String LISTENERS_TAG = "value-listeners";

	private static final String NORMALIZER_TAG = "value-normalizer";

	private static final String ICON_TAG = "dynamic-icon";

	private static final String SELECTOR_TAG = "selector";

	private static final String APPROVAL_TAG = "approval";

	private static final String RESOLVER_TAG = "instance-resolver";

	/**
	 * Script reporting its arguments in a fixed order, whatever order it receives them in.
	 */
	private static final String REPORT =
		"throw(toString($object == null, '|', $attribute == null, '|', $oldValue, '|', $newValue))";

	private static final String REPORTED = "false|true|old|new";

	/**
	 * Configuration with a property of the type of
	 * {@link com.top_logic.layout.form.component.SelectorComponent.Config#getDefaultSelectionProvider()}.
	 */
	public interface Selector extends ConfigurationItem {
		@Name(SelectorComponent.Config.DEFAULT_SELECTION_PROVIDER)
		PolymorphicConfiguration<? extends ListSelectionProvider> getDefaultSelectionProvider();
	}

	public void testPropertiesAcceptScript() {
		assertAcceptsScript(Provider.class, "impl");
		assertAcceptsScript(TLChangeHandlers.class, TLChangeHandlers.HANDLERS_ATTRIBUTE);
		assertAcceptsScript(TLValueListeners.class, TLValueListeners.LISTENERS_ATTRIBUTE);
		assertAcceptsScript(TLValueNormalizer.class, TLValueNormalizer.NORMALIZERS);
		assertAcceptsScript(TLDynamicIcon.class, "icon-provider");
		assertAcceptsScript(SelectorComponent.Config.class, SelectorComponent.Config.DEFAULT_SELECTION_PROVIDER);
	}

	private static void assertAcceptsScript(Class<? extends ConfigurationItem> type, String propertyName) {
		PropertyDescriptor property = TypedConfiguration.getConfigurationDescriptor(type).getProperty(propertyName);
		assertNotNull(propertyName, property);
		assertTrue(propertyName, ScriptImplementations.acceptsScript(property));
	}

	public void testModelProvider() throws Exception {
		ModelProvider direct = modelProvider("<model impl=\"list('a', 'b')\"/>");
		assertTrue(Proxy.isProxyClass(direct.getClass()));
		ModelProvider element = modelProvider("<model><impl>list('a', 'b')</impl></model>");
		ModelProvider adapter = modelProvider("<model><script expr=\"list('a', 'b')\"/></model>");
		assertTrue(adapter instanceof ModelProviderByExpression);

		assertEquals(list("a", "b"), direct.getBusinessModel(null));
		assertEquals(adapter.getBusinessModel(null), direct.getBusinessModel(null));
		assertEquals(adapter.getBusinessModel(null), element.getBusinessModel(null));
	}

	public void testModelProviderWithoutModel() throws Exception {
		assertNull(modelProvider("<model impl=\"null\"/>").getBusinessModel(null));
		assertNull("Expression of the adapter is optional.",
			modelProvider("<model><script/></model>").getBusinessModel(null));
	}

	/**
	 * An expression without parameters given as attribute value is read as script, not as the name
	 * of an implementation class.
	 */
	public void testModelExpressionIsScript() throws Exception {
		for (String expression : list("`tl.core#ROOT`", "currentUser().get(`tl.accounts:Person#contact`)",
			"[currentRevision()]", "all(`tl.accounts:Person`)", "null", "42")) {
			Provider config = read(Provider.class, MODEL_TAG,
				"<model impl=\"" + TagUtil.encodeXMLAttribute(expression) + "\"/>");
			assertTrue(expression, config.getImpl() instanceof ScriptImplementation.Config<?>);
		}
		Provider java = read(Provider.class, MODEL_TAG,
			"<model impl=\"" + ModelProviderByExpression.class.getName() + "\"/>");
		assertEquals(ModelProviderByExpression.class, java.getImpl().getImplementationClass());
	}

	private ModelProvider modelProvider(String xml) throws Exception {
		return TypedConfigUtil.createInstance(read(Provider.class, MODEL_TAG, xml).getImpl());
	}

	public void testChangeHandler() throws Exception {
		TLChangeHandlers directConfig = read(TLChangeHandlers.class, HANDLERS_TAG,
			"<change-handlers><handler without-security=\"true\""
				+ " changed=\"object -> attribute -> oldValue -> newValue -> " + REPORT + "\"/></change-handlers>");
		PolymorphicConfiguration<? extends TLChangeHandler> script = directConfig.getHandlers().get(0);
		assertTrue("Evaluated without access checks like the adapter.",
			((WithScriptSecurity) script).isWithoutSecurity());
		TLChangeHandler direct = TypedConfigUtil.createInstance(script);
		assertTrue(Proxy.isProxyClass(direct.getClass()));

		TLChangeHandlers adapterConfig = read(TLChangeHandlers.class, HANDLERS_TAG,
			"<change-handlers><script operation=\"object -> newValue -> oldValue -> attribute -> " + REPORT
				+ "\"/></change-handlers>");
		TLChangeHandler adapter = TypedConfigUtil.createInstance(adapterConfig.getHandlers().get(0));
		assertTrue(adapter instanceof ChangeHandlerByExpression);

		TLClassifier object = object();
		String directReport = report(() -> direct.changed(object, null, "old", "new", null));
		assertEquals(REPORTED, directReport);
		assertEquals(report(() -> adapter.changed(object, null, "old", "new", null)), directReport);
	}

	/**
	 * A script declaring a parameter for the commit actions, which it does not receive, is rejected
	 * when the handler is created.
	 */
	public void testChangeHandlerWithoutCommitActions() throws Exception {
		TLChangeHandlers config = read(TLChangeHandlers.class, HANDLERS_TAG,
			"<change-handlers><handler"
				+ " changed=\"object -> attribute -> oldValue -> newValue -> commitActions -> " + REPORT
				+ "\"/></change-handlers>");
		try {
			TypedConfigUtil.createInstance(config.getHandlers().get(0));
			fail("More parameters than arguments.");
		} catch (Throwable ex) {
			assertTooManyParameters(ex, "(object, attribute, oldValue, newValue)");
		}
	}

	public void testValueListener() throws Exception {
		TLValueListeners directConfig = read(TLValueListeners.class, LISTENERS_TAG,
			"<value-listeners><listener value-changed=\"object -> attribute -> oldValue -> newValue -> " + REPORT
				+ "\"/></value-listeners>");
		AttributeValueListener direct = TypedConfigUtil.createInstance(directConfig.getListeners().get(0));
		assertTrue(Proxy.isProxyClass(direct.getClass()));

		TLValueListeners adapterConfig = read(TLValueListeners.class, LISTENERS_TAG,
			"<value-listeners><script operation=\"object -> newValue -> oldValue -> attribute -> " + REPORT
				+ "\"/></value-listeners>");
		AttributeValueListener adapter = TypedConfigUtil.createInstance(adapterConfig.getListeners().get(0));
		assertTrue(adapter instanceof ValueListenerByExpression);

		String directReport = report(() -> direct.valueChanged(null, null, "old", "new"));
		assertEquals("true|true|old|new", directReport);
		assertEquals(report(() -> adapter.valueChanged(null, null, "old", "new")), directReport);
	}

	/**
	 * A script omitting trailing parameters ignores the arguments passed for them.
	 */
	public void testValueListenerWithLessParameters() throws Exception {
		TLValueListeners config = read(TLValueListeners.class, LISTENERS_TAG,
			"<value-listeners><listener value-changed=\"object -> attribute -> oldValue -> throw($oldValue)\"/>"
				+ "</value-listeners>");
		AttributeValueListener listener = TypedConfigUtil.createInstance(config.getListeners().get(0));
		assertEquals("old", report(() -> listener.valueChanged(null, null, "old", "new")));
	}

	public void testNormalizer() throws Exception {
		String body = "toString($value, ':', $object == null)";
		TLValueNormalizer directConfig = read(TLValueNormalizer.class, NORMALIZER_TAG,
			"<value-normalizer><normalizer normalize=\"object -> attribute -> value -> " + body
				+ "\"/></value-normalizer>");
		ValueNormalizer direct = TypedConfigUtil.createInstance(directConfig.getNormalizers().get(0));
		assertTrue(Proxy.isProxyClass(direct.getClass()));

		TLValueNormalizer adapterConfig = read(TLValueNormalizer.class, NORMALIZER_TAG,
			"<value-normalizer><normalize-by-expression function=\"value -> object -> " + body
				+ "\"/></value-normalizer>");
		ValueNormalizer adapter = TypedConfigUtil.createInstance(adapterConfig.getNormalizers().get(0));
		assertTrue(adapter instanceof NormalizeByExpression);

		assertEquals("x:true", direct.normalize(null, null, "x"));
		assertEquals(adapter.normalize(null, null, "x"), direct.normalize(null, null, "x"));
		assertEquals(adapter.normalize(object(), null, "x"), direct.normalize(object(), null, "x"));
	}

	public void testNormalizerResultNotConverted() throws Exception {
		TLValueNormalizer config = read(TLValueNormalizer.class, NORMALIZER_TAG,
			"<value-normalizer><normalizer normalize=\"object -> attribute -> value -> $value\"/></value-normalizer>");
		ValueNormalizer normalizer = TypedConfigUtil.createInstance(config.getNormalizers().get(0));
		Object value = Arrays.asList("a", "b");
		assertSame(value, normalizer.normalize(null, null, value));
		assertNull(normalizer.normalize(null, null, null));
	}

	public void testListSelectionProvider() throws Exception {
		assertSelection(list("b"), "$options.filter(o -> $o != $model && $o != $lastSelection)");
		assertSelection(list("m"), "$options.firstElement()");
		assertSelection(list(), "null");
		assertSelection(list("a"), "$lastSelection");
	}

	private void assertSelection(List<?> expected, String body) throws Exception {
		Selector directConfig = read(Selector.class, SELECTOR_TAG,
			"<selector><defaultSelectionProvider><![CDATA[model -> options -> lastSelection -> " + body
				+ "]]></defaultSelectionProvider></selector>");
		ListSelectionProvider direct = TypedConfigUtil.createInstance(directConfig.getDefaultSelectionProvider());
		assertTrue(Proxy.isProxyClass(direct.getClass()));

		Selector adapterConfig = read(Selector.class, SELECTOR_TAG,
			"<selector><defaultSelectionProvider class=\"" + ListSelectionProviderByExpression.class.getName()
				+ "\"><function><![CDATA[options -> model -> lastSelection -> " + body
				+ "]]></function></defaultSelectionProvider></selector>");
		ListSelectionProvider adapter = TypedConfigUtil.createInstance(adapterConfig.getDefaultSelectionProvider());

		List<String> options = list("m", "a", "b");
		Collection<?> directSelection = direct.computeDefaultSelection("m", options, "a");
		assertEquals(expected, new ArrayList<>(directSelection));
		assertEquals(new ArrayList<>(adapter.computeDefaultSelection("m", options, "a")),
			new ArrayList<>(directSelection));
	}

	public void testIconProvider() throws Exception {
		assertIcon("css:fas fa-car-side", "css:fas fa-car-side");
		assertIcon("css:fas fa-bug", "  css:fas fa-bug ");
		assertIcon(null, "");
		assertIcon(null, null);
		assertIcon(null, Integer.valueOf(42));
		assertIcon(null, list("css:fas fa-bug"));
		assertIcon(null, object());

		ThemeImage image = ThemeImage.fromValue("css:fas fa-bug");
		assertSame(image, iconProvider().getIcon(image, Flavor.DEFAULT));
	}

	/**
	 * The default overload of the icon lookup calls the script.
	 */
	public void testIconProviderDefaultOverload() throws Exception {
		assertEquals("css:fas fa-bug", iconProvider().getIcon("css:fas fa-bug").toEncodedForm());
	}

	/**
	 * A script declaring a parameter for the flavor, which it does not receive, is rejected when
	 * the configuration is read.
	 */
	public void testIconProviderWithoutFlavor() {
		try {
			iconProvider("<dynamic-icon icon-provider=\"x -> flavor -> $x\"/>");
			fail("More parameters than arguments.");
		} catch (Throwable ex) {
			assertTooManyParameters(ex, "(object)");
		}
	}

	private static void assertTooManyParameters(Throwable ex, String expectedParameters) {
		StringBuilder messages = new StringBuilder();
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			messages.append(cause.getMessage()).append('\n');
		}
		assertTrue(messages.toString(), messages.toString().contains("Expected parameters: " + expectedParameters));
	}

	private void assertIcon(String expected, Object value) throws Exception {
		IconProvider direct = iconProvider();
		assertTrue(Proxy.isProxyClass(direct.getClass()));
		IconProvider adapter =
			iconProvider("<dynamic-icon><icon-by-expression icon=\"x -> $x\"/></dynamic-icon>");
		assertTrue(adapter instanceof IconProviderByExpression);

		assertEquals(expected, encoded(direct.getIcon(value, Flavor.DEFAULT)));
		assertEquals(encoded(adapter.getIcon(value, Flavor.DEFAULT)), encoded(direct.getIcon(value, Flavor.DEFAULT)));
	}

	private static String encoded(ThemeImage image) {
		return image == null ? null : image.toEncodedForm();
	}

	private IconProvider iconProvider() throws Exception {
		return iconProvider("<dynamic-icon icon-provider=\"x -> $x\"/>");
	}

	private IconProvider iconProvider(String xml) throws Exception {
		return TypedConfigUtil.createInstance(read(TLDynamicIcon.class, ICON_TAG, xml).getIconProvider());
	}

	/**
	 * The message the given action aborts with, <code>null</code> if it completes.
	 */
	private static String report(Runnable action) {
		try {
			action.run();
			return null;
		} catch (TopLogicException ex) {
			return Resources.getInstance().getString(ex.getErrorKey());
		}
	}

	public void testExecutabilityRule() throws Exception {
		assertAcceptsScript(ConfiguredApprovalRule.Config.class, ConfiguredApprovalRule.Config.EXECUTABILITY);
		assertAcceptsScript(CommandHandler.ExecutabilityConfig.class, CommandHandler.ExecutabilityConfig.EXECUTABILITY_PROPERTY);

		ExecutabilityCheck direct = executability("<rule is-executable=\"model -> $model\"/>");
		assertTrue(Proxy.isProxyClass(direct.getClass()));
		ExecutabilityCheck hiding = executability("<rule-by-expression decision=\"model -> $model\"/>");
		ExecutabilityCheck disabling =
			executability("<rule-by-expression show-disabled=\"true\" decision=\"model -> $model\"/>");

		for (Object allowed : new Object[] { null, Boolean.TRUE }) {
			assertSame(ExecutableState.EXECUTABLE, direct.isExecutable(null, allowed, Collections.emptyMap()));
			assertSame(ExecutableState.EXECUTABLE, hiding.isExecutable(null, allowed, Collections.emptyMap()));
			assertSame(ExecutableState.EXECUTABLE, disabling.isExecutable(null, allowed, Collections.emptyMap()));
		}

		assertSame("Like the adapter without the option.", hiding.isExecutable(null, Boolean.FALSE, null),
			direct.isExecutable(null, Boolean.FALSE, null));
		assertSame(ExecutableState.NOT_EXEC_HIDDEN, direct.isExecutable(null, Boolean.FALSE, null));

		ResKey reason = ResKey.text("Not now.");
		for (Object denied : new Object[] { reason, "Not now.", Double.valueOf(42) }) {
			ExecutableState state = direct.isExecutable(null, denied, null);
			assertTrue(state.isDisabled());
			assertEquals("Like the adapter displaying the command disabled.",
				disabling.isExecutable(null, denied, null).getI18NReasonKey(), state.getI18NReasonKey());
		}
		assertEquals(reason, direct.isExecutable(null, "Not now.", null).getI18NReasonKey());
		assertEquals(com.top_logic.tool.execution.I18NConstants.ERROR_DISABLED,
			direct.isExecutable(null, Double.valueOf(42), null).getI18NReasonKey());
	}

	/**
	 * A script declaring parameters for the component or the arguments of the command, which it
	 * does not receive, is rejected.
	 */
	public void testExecutabilityRuleWithComponent() {
		try {
			executability("<rule is-executable=\"component -> model -> $model\"/>");
			fail("More parameters than arguments.");
		} catch (Throwable ex) {
			assertTooManyParameters(ex, "(model)");
		}
	}

	/**
	 * The list of rules of a command keeps its short form naming rules, and accepts scripts as
	 * elements.
	 */
	public void testExecutabilityRuleBesideShortForm() throws Exception {
		CommandHandler.ExecutabilityConfig mixed = read(CommandHandler.ExecutabilityConfig.class, APPROVAL_TAG,
			"<" + APPROVAL_TAG + "><executability>"
				+ "<reference rule-id=\"InViewMode\"/><rule is-executable=\"model -> $model\"/>"
				+ "</executability></" + APPROVAL_TAG + ">");
		assertEquals(2, mixed.getExecutability().size());
		assertTrue(mixed.getExecutability().get(0) instanceof RuleReference.Config);

		StringWriter buffer = new StringWriter();
		try (ConfigurationWriter writer = new ConfigurationWriter(buffer)) {
			writer.write(APPROVAL_TAG, CommandHandler.ExecutabilityConfig.class, mixed);
		}
		String xml = buffer.toString();
		assertTrue(xml, xml.contains("is-executable="));
		assertEquals(mixed, read(CommandHandler.ExecutabilityConfig.class, APPROVAL_TAG, xml));

		CommandHandler.ExecutabilityConfig shortForm = read(CommandHandler.ExecutabilityConfig.class, APPROVAL_TAG,
			"<" + APPROVAL_TAG + " executability=\"InViewMode\"/>");
		assertEquals("InViewMode", ((RuleReference.Config) shortForm.getExecutability().get(0)).getRuleId());

		ConfiguredApprovalRule.Config approval = read(ConfiguredApprovalRule.Config.class, APPROVAL_TAG,
			"<" + APPROVAL_TAG + "><executability><rule is-executable=\"model -> $model\"/></executability></"
				+ APPROVAL_TAG + ">");
		ExecutabilityCheck rule = TypedConfigUtil.createInstance(approval.getExecutability().get(0));
		assertSame(ExecutableState.NOT_EXEC_HIDDEN, rule.isExecutable(null, Boolean.FALSE, null));
	}

	/**
	 * An approval rule deciding by a script is evaluated without any user interface.
	 */
	public void testApprovalRuleWithoutContext() throws Exception {
		for (String check : new String[] {
			"<rule is-executable=\"model -> $model\"/>",
			"<rule-by-expression decision=\"model -> $model\"/>" }) {
			ConfiguredApprovalRule.Config config = read(ConfiguredApprovalRule.Config.class, APPROVAL_TAG,
				"<" + APPROVAL_TAG + "><executability>" + check + "</executability></" + APPROVAL_TAG + ">");
			ConfiguredApprovalRule rule =
				new ConfiguredApprovalRule(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);

			assertSame(check, ExecutableState.EXECUTABLE, approve(rule, Boolean.TRUE));
			assertSame(check, ExecutableState.NOT_EXEC_HIDDEN, approve(rule, Boolean.FALSE));
		}
	}

	private static ExecutableState approve(ConfiguredApprovalRule rule, Object model) {
		return rule.isExecutable(null, SimpleBoundCommandGroup.WRITE, null, model, Collections.emptyMap());
	}

	/**
	 * A property expecting an {@link ExecutabilityRule} accepts a script, too.
	 */
	public void testScriptOfExecutabilityRule() throws Exception {
		ScriptedRuleConfig config = read(ScriptedRuleConfig.class, APPROVAL_TAG,
			"<" + APPROVAL_TAG + "><rule is-executable=\"model -> $model\"/></" + APPROVAL_TAG + ">");
		ExecutabilityRule rule = TypedConfigUtil.createInstance(config.getRule());
		assertSame(ExecutableState.EXECUTABLE, rule.isExecutable(null, Boolean.TRUE, null));
		assertSame(ExecutableState.NOT_EXEC_HIDDEN, rule.isExecutable(null, Boolean.FALSE, null));

		ApprovalContext noContext = null;
		assertSame(ExecutableState.NOT_EXEC_HIDDEN, rule.isExecutable(noContext, Boolean.FALSE, null));
	}

	/** Configuration with a property expecting an {@link ExecutabilityRule}. */
	public interface ScriptedRuleConfig extends ConfigurationItem {
		/** The rule to test. */
		PolymorphicConfiguration<? extends ExecutabilityRule> getRule();
	}

	private ExecutabilityCheck executability(String rule) throws Exception {
		CommandHandler.ExecutabilityConfig config = read(CommandHandler.ExecutabilityConfig.class, APPROVAL_TAG,
			"<" + APPROVAL_TAG + "><executability>" + rule + "</executability></"
				+ APPROVAL_TAG + ">");
		return TypedConfigUtil.createInstance(config.getExecutability().get(0));
	}

	public void testInstanceResolver() throws Exception {
		assertAcceptsScript(TLInstanceResolver.class, "impl");

		InstanceResolver direct = resolver("<impl build-id=\"object -> $object == null ? 'none' : 'some'\""
			+ " resolve=\"context -> kind -> id -> if($kind == 'k' &amp;&amp; $id == 'i', $context, null)\"/>");
		assertTrue(Proxy.isProxyClass(direct.getClass()));
		InstanceResolver adapter =
			resolver("<resolver-by-expression identity=\"object -> $object == null ? 'none' : 'some'\""
				+ " resolver=\"id -> context -> if($id == 'i', $context, null)\"/>");
		assertTrue(adapter instanceof InstanceResolverByExpression);

		TLClassifier object = object();
		assertSame(object, direct.resolve(null, object, "k", "i"));
		assertSame(adapter.resolve(null, object, "k", "i"), direct.resolve(null, object, "k", "i"));
		assertNull(direct.resolve(null, object, "k", "other"));
		assertNull(direct.resolve(null, object, "other", "i"));
		assertEquals("some", direct.buildId(object));
		assertEquals(adapter.buildId(object), direct.buildId(object));
		direct.initType(null);

		try {
			direct.resolve(null, "no object", "k", "i");
			fail("No object resolved.");
		} catch (TopLogicException ex) {
			// Expected.
		}
	}

	/**
	 * A script declaring a parameter for the log, which it does not receive, is rejected and both
	 * methods must be implemented.
	 */
	public void testInstanceResolverErrors() throws Exception {
		TLInstanceResolver surplus = read(TLInstanceResolver.class, RESOLVER_TAG, "<" + RESOLVER_TAG
			+ "><impl build-id=\"object -> 'id'\" resolve=\"log -> context -> kind -> id -> $context\"/></"
			+ RESOLVER_TAG + ">");
		try {
			TypedConfigUtil.createInstance(surplus.getImpl());
			fail("More parameters than arguments.");
		} catch (Throwable ex) {
			assertTooManyParameters(ex, "(context, kind, id)");
		}
		try {
			resolver("<impl build-id=\"object -> 'id'\"/>");
			fail("Method not implemented.");
		} catch (Throwable ex) {
			// Expected.
		}
	}

	private InstanceResolver resolver(String impl) throws Exception {
		TLInstanceResolver config =
			read(TLInstanceResolver.class, RESOLVER_TAG, "<" + RESOLVER_TAG + ">" + impl + "</" + RESOLVER_TAG + ">");
		return TypedConfigUtil.createInstance(config.getImpl());
	}

	private static TLClassifier object() {
		TLModelImpl model = new TLModelImpl();
		model.addCoreModule();
		TLModule module = TLModelUtil.addModule(model, "test");
		TLEnumeration status = TLModelUtil.addEnumeration(module, "Status");
		return TLModelUtil.addClassifier(status, "closed");
	}

	@SuppressWarnings("unchecked")
	private static <T extends ConfigurationItem> T read(Class<T> type, String tag, String xml) throws Exception {
		Map<String, ConfigurationDescriptor> descriptors =
			Collections.singletonMap(tag, TypedConfiguration.getConfigurationDescriptor(type));
		Protocol log = new AssertProtocol();
		ConfigurationItem result = new ConfigurationReader(new DefaultInstantiationContext(log), descriptors)
			.setSource(CharacterContents.newContent(xml)).read();
		log.checkErrors();
		return (T) result;
	}

	public static Test suite() {
		return suite(TestDirectScriptsOfAdapters.class);
	}

}
