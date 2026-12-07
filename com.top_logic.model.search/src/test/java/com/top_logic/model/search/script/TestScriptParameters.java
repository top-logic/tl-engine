/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.script;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.Protocol;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.config.script.MethodProperty;
import com.top_logic.basic.config.script.ScriptHidden;
import com.top_logic.basic.config.script.ScriptImplementations;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.knowledge.service.CommitActions;
import com.top_logic.layout.Flavor;
import com.top_logic.layout.channel.linking.Provider;
import com.top_logic.layout.component.model.ModelProvider;
import com.top_logic.layout.form.values.edit.ScriptImplementationLabels;
import com.top_logic.layout.provider.icon.IconProvider;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLChangeHandler;
import com.top_logic.model.annotate.TLChangeHandlers;
import com.top_logic.model.annotate.ui.TLDynamicIcon;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.dom.Expr;

/**
 * Test case for the arguments a TL-Script implementing a method receives: the parameters annotated
 * {@link ScriptHidden} are not passed, and an abstract method overloaded by default methods is
 * implemented by the script.
 */
@SuppressWarnings("javadoc")
public class TestScriptParameters extends AbstractSearchExpressionTest {

	private static final String ROOT_TAG = "uses";

	/**
	 * Interface with a hidden parameter between two passed ones.
	 */
	public interface Middle {
		String join(Object x, @ScriptHidden Object context, Object y);
	}

	/**
	 * Interface whose single parameter is hidden.
	 */
	public interface AllHidden {
		Object get(@ScriptHidden Object context);
	}

	/**
	 * Interface with a hidden parameter before a variable arity parameter.
	 */
	public interface HiddenBeforeVarArgs {
		Object call(@ScriptHidden Object context, Object... args);
	}

	/**
	 * Interface with a hidden variable arity parameter.
	 */
	public interface HiddenVarArgs {
		Object call(Object x, @ScriptHidden Object... rest);
	}

	/**
	 * Interface whose abstract method is overloaded by a default method.
	 */
	public interface WithDefaultOverload {
		String name(Object x, @ScriptHidden Object flavor);

		default String name(Object x) {
			return name(x, "default") + "!";
		}
	}

	/**
	 * Interface with two abstract overloads.
	 */
	public interface TwoAbstract {
		Object call(Object x);

		Object call(Object x, Object y);
	}

	public interface Uses extends ConfigurationItem {
		String MIDDLE = "middle";

		String ALL_HIDDEN = "all-hidden";

		String HIDDEN_BEFORE_VAR_ARGS = "hidden-before-var-args";

		String HIDDEN_VAR_ARGS = "hidden-var-args";

		String WITH_DEFAULT_OVERLOAD = "with-default-overload";

		String TWO_ABSTRACT = "two-abstract";

		@Name(MIDDLE)
		PolymorphicConfiguration<? extends Middle> getMiddle();

		@Name(ALL_HIDDEN)
		PolymorphicConfiguration<? extends AllHidden> getAllHidden();

		@Name(HIDDEN_BEFORE_VAR_ARGS)
		PolymorphicConfiguration<? extends HiddenBeforeVarArgs> getHiddenBeforeVarArgs();

		@Name(HIDDEN_VAR_ARGS)
		PolymorphicConfiguration<? extends HiddenVarArgs> getHiddenVarArgs();

		@Name(WITH_DEFAULT_OVERLOAD)
		PolymorphicConfiguration<? extends WithDefaultOverload> getWithDefaultOverload();

		@Name(TWO_ABSTRACT)
		PolymorphicConfiguration<? extends TwoAbstract> getTwoAbstract();
	}

	/**
	 * The script receives the arguments of the parameters that are not hidden, in their Java
	 * order.
	 */
	public void testHiddenParameter() throws Exception {
		Middle middle = instance(read("<uses middle=\"x -> y -> toString($x, '-', $y)\"/>").getMiddle());
		assertEquals("a-b", middle.join("a", "context", "b"));
	}

	/**
	 * A script declaring a parameter for the hidden one declares more parameters than it receives
	 * arguments, which is a configuration error.
	 */
	public void testLambdaForHiddenParameter() {
		try {
			read("<uses all-hidden=\"context -> 42\"/>");
			fail("More parameters than arguments.");
		} catch (Throwable ex) {
			StringBuilder messages = new StringBuilder();
			for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
				messages.append(cause.getMessage()).append('\n');
			}
			assertTrue(messages.toString(), messages.toString().contains("Expected parameters: ()"));
		}
	}

	/**
	 * A method whose parameters are all hidden is implemented by a plain expression.
	 */
	public void testAllParametersHidden() throws Exception {
		AllHidden attribute = instance(read("<uses all-hidden=\"40 + 2\"/>").getAllHidden());
		assertEquals(42, ((Number) attribute.get("context")).intValue());

		AllHidden element =
			instance(read("<uses><all-hidden><get>'value'</get></all-hidden></uses>").getAllHidden());
		assertEquals("value", element.get("context"));
	}

	public void testHiddenParameterBeforeVarArgs() throws Exception {
		HiddenBeforeVarArgs fun =
			instance(read("<uses hidden-before-var-args=\"a -> b -> toString($a, '-', $b)\"/>")
				.getHiddenBeforeVarArgs());
		assertEquals("1-2", fun.call("context", "1", "2"));
		assertEquals("1-", fun.call("context", "1", null));
	}

	public void testHiddenVarArgs() throws Exception {
		HiddenVarArgs fun = instance(read("<uses hidden-var-args=\"x -> $x\"/>").getHiddenVarArgs());
		assertEquals("a", fun.call("a", "b", "c"));
		assertEquals("a", fun.call("a"));
	}

	/**
	 * An abstract method overloaded by a default method is implemented by the script, the default
	 * method keeps its Java implementation calling the script.
	 */
	public void testDefaultOverload() throws Exception {
		Uses uses = read("<uses with-default-overload=\"x -> toString('n:', $x)\"/>");
		WithDefaultOverload named = instance(uses.getWithDefaultOverload());
		assertEquals("n:a", named.name("a", "flavor"));
		assertEquals("Java implementation of the default overload.", "n:a!", named.name("a"));

		ScriptImplementationType type = ScriptImplementationType.of(WithDefaultOverload.class);
		assertEquals("One property for the overloaded method.", 1, type.getMethods().size());
		MethodProperty method = type.getMethods().get(0);
		assertTrue(method.isAbstract());
		assertEquals("name", method.getPropertyName());
		assertEquals(List.of(0), method.getScriptParameters());

		WithDefaultOverload element =
			instance(read("<uses><with-default-overload name=\"x -> 'e'\"/></uses>").getWithDefaultOverload());
		assertEquals("e!", element.name("a"));
	}

	public void testTwoAbstractOverloads() {
		ConfigurationException problem = null;
		try {
			ScriptImplementationType.of(TwoAbstract.class);
		} catch (ConfigurationException ex) {
			problem = ex;
		}
		assertNotNull("Two abstract overloads cannot be implemented by TL-Script.", problem);
		assertEquals(
			com.top_logic.basic.config.script.I18NConstants.ERROR_OVERLOADED_SCRIPT_METHOD__INTERFACE_METHOD.getKey(),
			problem.getErrorKey().getKey());

		boolean rejected = false;
		try {
			read("<uses><two-abstract call=\"x -> $x\"/></uses>");
		} catch (Exception | Error ex) {
			rejected = true;
		}
		assertTrue("A script for two abstract overloads is rejected when it is read.", rejected);
	}

	/**
	 * The script a configuration editor starts with and the documented arguments omit the hidden
	 * parameters.
	 */
	public void testEditorMetadata() throws Exception {
		Method changed = TLChangeHandler.class.getMethod("changed", TLObject.class, TLStructuredTypePart.class,
			Object.class, Object.class, CommitActions.class);
		assertEquals(List.of(0, 1, 2, 3), MethodProperty.getScriptParameters(changed));
		assertEquals("object -> attribute -> oldValue -> newValue -> null", skeleton(changed));
		String signature = ScriptImplementationLabels.signature(null, changed);
		assertTrue(signature, signature.contains("<code>newValue</code>"));
		assertFalse(signature, signature.contains("commitActions"));
		assertFalse(signature, signature.contains(CommitActions.class.getSimpleName()));

		Method getBusinessModel = ModelProvider.class.getMethod("getBusinessModel", LayoutComponent.class);
		assertEquals("null", skeleton(getBusinessModel));
		String noArguments = ScriptImplementationLabels.signature(null, getBusinessModel);
		assertFalse("No argument list: " + noArguments, noArguments.contains("<ul>"));

		Method getIcon = IconProvider.class.getMethod("getIcon", Object.class, Flavor.class);
		assertEquals("object -> null", skeleton(getIcon));

		Method join = Middle.class.getMethod("join", Object.class, Object.class, Object.class);
		assertEquals("Position among the passed arguments.", "arg2",
			ScriptImplementationLabels.genericArgumentName(join, 2));
		assertEquals("arg1", ScriptImplementationLabels.genericArgumentName(join, 0));
	}

	/**
	 * The script configuration created for a property is pre-filled with the passed arguments.
	 */
	public void testCreatedScriptConfig() throws Exception {
		assertPrefilled("null", Provider.class, "impl");
		assertPrefilled("object -> null", TLDynamicIcon.class, "icon-provider");
		assertPrefilled("object -> attribute -> oldValue -> newValue -> null", TLChangeHandlers.class,
			TLChangeHandlers.HANDLERS_ATTRIBUTE);
	}

	private static void assertPrefilled(String expected, Class<? extends ConfigurationItem> type, String name)
			throws ConfigurationException {
		PropertyDescriptor property = TypedConfiguration.getConfigurationDescriptor(type).getProperty(name);
		assertTrue(name, ScriptImplementations.acceptsScript(property));
		PolymorphicConfiguration<?> script = ScriptImplementations.createScriptConfig(property);
		ScriptImplementationType scriptType = ScriptImplementationType.forDescriptor(script.descriptor());
		MethodProperty method = scriptType.getFunctionalMethod();
		Expr expression = (Expr) script.value(scriptType.getProperty(method));
		assertEquals(expected, ExprFormat.INSTANCE.getSpecification(expression));
	}

	private static String skeleton(Method method) throws ConfigurationException {
		return ExprFormat.INSTANCE.getSpecification(TLScriptImplementationProvider.skeleton(method));
	}

	private static <T> T instance(PolymorphicConfiguration<? extends T> config) {
		return TypedConfigUtil.createInstance(config);
	}

	private static Uses read(String xml) throws Exception {
		Map<String, ConfigurationDescriptor> descriptors =
			Collections.singletonMap(ROOT_TAG, TypedConfiguration.getConfigurationDescriptor(Uses.class));
		Protocol log = new AssertProtocol();
		ConfigurationItem result = new ConfigurationReader(new DefaultInstantiationContext(log), descriptors)
			.setSource(CharacterContents.newContent(xml)).read();
		log.checkErrors();
		return (Uses) result;
	}

	public static Test suite() {
		return suite(TestScriptParameters.class);
	}

}
