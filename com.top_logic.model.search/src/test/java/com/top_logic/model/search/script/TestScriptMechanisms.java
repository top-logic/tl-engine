/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.script;

import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import junit.framework.Test;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.Protocol;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.ConfigurationWriter;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.InstanceFormat;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.json.JsonConfigurationReader;
import com.top_logic.basic.config.json.JsonConfigurationWriter;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.config.script.MethodProperty;
import com.top_logic.basic.config.script.ScriptArgumentConversion;
import com.top_logic.basic.config.script.ScriptArgumentConverter;
import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ScriptHidden;
import com.top_logic.basic.config.script.ScriptIntermediateResult;
import com.top_logic.basic.config.script.ScriptWithoutSecurity;
import com.top_logic.basic.config.script.ValueConverter;
import com.top_logic.basic.func.Function0;
import com.top_logic.basic.func.IFunction1;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.layout.ScriptFunction1;
import com.top_logic.layout.form.values.PropertyOptions;
import com.top_logic.layout.form.values.edit.EditorFactory;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.initializer.InitializerIndex;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.Visitor;
import com.top_logic.model.security.DiscoverRight;

/**
 * Test case for the annotations describing a method to its TL-Script implementation: methods
 * excluded from scripts, scripts that always run without access checks, argument conversions,
 * values with an annotated format, functions returned as implementations of functional
 * interfaces, and the check of the number of script parameters.
 */
@SuppressWarnings("javadoc")
public class TestScriptMechanisms extends AbstractSearchExpressionTest {

	private static final String ROOT_TAG = "uses";

	/**
	 * Interface with a default method that is no property of a script implementation.
	 */
	public interface HiddenDefault {
		Object call(Object x);

		@ScriptHidden
		default String info() {
			return "java";
		}

		default String other() {
			return "other";
		}
	}

	/**
	 * Sub interface overriding a hidden method without repeating the annotation.
	 */
	public interface HiddenDefaultSub extends HiddenDefault {
		@Override
		default String info() {
			return "sub";
		}
	}

	/**
	 * Interface with a hidden method that has no Java implementation.
	 */
	public interface HiddenAbstract {
		Object call(Object x);

		@ScriptHidden
		Object internal();
	}

	/**
	 * Interface with a method whose script must run without access checks.
	 */
	public interface Forced {
		@ScriptWithoutSecurity
		Object forced(Object probe);

		Object normal(Object probe);
	}

	/**
	 * Sub interface overriding the forced method without repeating the annotation.
	 */
	public interface ForcedSub extends Forced {
		@Override
		Object forced(Object probe);
	}

	/**
	 * Interface with a method whose script computes an intermediate result.
	 */
	public interface Intermediate {
		@ScriptIntermediateResult
		Object step(Object probe);

		Object normal(Object probe);
	}

	/**
	 * Sub interface overriding the method computing an intermediate result without repeating the
	 * annotation.
	 */
	public interface IntermediateSub extends Intermediate {
		@Override
		Object step(Object probe);
	}

	/**
	 * {@link ScriptArgumentConverter} marking the converted value.
	 */
	public static class Wrap implements ScriptArgumentConverter {
		@Override
		public Object toScript(Object javaValue) {
			return "<" + javaValue + ">";
		}
	}

	/**
	 * Interface with converted arguments.
	 */
	public interface ConvertedArguments {
		Object call(@ScriptArgumentConversion(Wrap.class) Object x, Object y);

		default Object all(@ScriptHidden Object context, @ScriptArgumentConversion(Wrap.class) Object... values) {
			return null;
		}
	}

	/**
	 * {@link ValueConverter} for a configured list of names.
	 */
	public static class ToSortedUpperCase implements ValueConverter {
		@Override
		public Object fromScript(Object scriptValue) {
			Set<String> result = new TreeSet<>();
			for (Object name : (List<?>) scriptValue) {
				result.add(name.toString().toUpperCase());
			}
			return result;
		}
	}

	/**
	 * Options of {@link WithFormat#names()}.
	 */
	public static class NameOptions extends Function0<List<String>> {
		@Override
		public List<String> apply() {
			return List.of("a", "b", "c");
		}
	}

	/**
	 * Interface with methods implemented by values whose format the methods declare.
	 */
	public interface WithFormat {
		Object call(Object x);

		@Format(CommaSeparatedStrings.class)
		@ScriptConversion(ToSortedUpperCase.class)
		@Options(fun = NameOptions.class)
		@Label("Chosen names")
		Set<String> names();

		@Format(CommaSeparatedStrings.class)
		default List<String> plain() {
			return List.of("default");
		}
	}

	/**
	 * Interface with a method implemented by a configured instance.
	 */
	public interface WithInstance {
		Object call(Object x);

		@InstanceFormat
		default Comparator<Object> order() {
			return null;
		}
	}

	/**
	 * A {@link Comparator} configured by its class.
	 */
	public static class ByString implements Comparator<Object> {
		@Override
		public int compare(Object o1, Object o2) {
			return String.valueOf(o1).compareTo(String.valueOf(o2));
		}
	}

	/**
	 * Interface returning a functional interface.
	 */
	public interface ComparatorProvider {
		Comparator<Object> by(Object direction);
	}

	/**
	 * Functional interface observing the evaluation of its script.
	 */
	public interface ProbeFunction {
		Object run(Object probe, @ScriptHidden Object context);
	}

	/**
	 * Functional interface whose script must run without access checks.
	 */
	public interface ForcedFunction {
		@ScriptWithoutSecurity
		Object run(Object probe);
	}

	/**
	 * Interface returning functional interfaces.
	 */
	public interface FunctionProvider {
		ProbeFunction probe(Object probe);

		default ForcedFunction forced(Object probe) {
			return null;
		}

		default ComparatorProvider nested() {
			return null;
		}
	}

	/**
	 * Interface with two visible parameters.
	 */
	public interface TwoArguments {
		Object call(Object x, @ScriptHidden Object context, Object y);
	}

	public interface Uses extends ConfigurationItem {
		String HIDDEN_DEFAULT = "hidden-default";

		String HIDDEN_DEFAULT_SUB = "hidden-default-sub";

		String HIDDEN_ABSTRACT = "hidden-abstract";

		String FORCED = "forced";

		String FORCED_SUB = "forced-sub";

		String INTERMEDIATE = "intermediate";

		String INTERMEDIATE_SUB = "intermediate-sub";

		String CONVERTED = "converted";

		String WITH_FORMAT = "with-format";

		String WITH_INSTANCE = "with-instance";

		String COMPARATOR = "comparator";

		String FUNCTIONS = "functions";

		String TWO_ARGUMENTS = "two-arguments";

		String FUNCTION = "function";

		String COMPARATOR_FUNCTION = "comparator-function";

		String SCRIPT_FUNCTION = "script-function";

		@Name(HIDDEN_DEFAULT)
		PolymorphicConfiguration<? extends HiddenDefault> getHiddenDefault();

		@Name(HIDDEN_DEFAULT_SUB)
		PolymorphicConfiguration<? extends HiddenDefaultSub> getHiddenDefaultSub();

		@Name(HIDDEN_ABSTRACT)
		PolymorphicConfiguration<? extends HiddenAbstract> getHiddenAbstract();

		@Name(FORCED)
		PolymorphicConfiguration<? extends Forced> getForced();

		@Name(FORCED_SUB)
		PolymorphicConfiguration<? extends ForcedSub> getForcedSub();

		@Name(INTERMEDIATE)
		PolymorphicConfiguration<? extends Intermediate> getIntermediate();

		@Name(INTERMEDIATE_SUB)
		PolymorphicConfiguration<? extends IntermediateSub> getIntermediateSub();

		@Name(CONVERTED)
		PolymorphicConfiguration<? extends ConvertedArguments> getConverted();

		@Name(WITH_FORMAT)
		PolymorphicConfiguration<? extends WithFormat> getWithFormat();

		@Name(WITH_INSTANCE)
		PolymorphicConfiguration<? extends WithInstance> getWithInstance();

		@Name(COMPARATOR)
		PolymorphicConfiguration<? extends ComparatorProvider> getComparator();

		@Name(FUNCTIONS)
		PolymorphicConfiguration<? extends FunctionProvider> getFunctions();

		@Name(TWO_ARGUMENTS)
		PolymorphicConfiguration<? extends TwoArguments> getTwoArguments();

		@Name(FUNCTION)
		PolymorphicConfiguration<? extends IFunction1<String, Object>> getFunction();

		@Name(SCRIPT_FUNCTION)
		ScriptFunction1<Object, Object> getScriptFunction();

		@Name(COMPARATOR_FUNCTION)
		PolymorphicConfiguration<? extends IFunction1<Comparator<Object>, Object>> getComparatorFunction();
	}

	/**
	 * A function passed to a script that reports whether it is called on behalf of the current
	 * user, i.e. whether the calling script is evaluated with access checks.
	 */
	private static final class SecurityProbe extends SearchExpression {

		final List<Boolean> _calls = new ArrayList<>();

		@Override
		protected Object internalEval(EvalContext definitions, Args args) {
			if (!args.hasValue()) {
				return this;
			}
			boolean forUser = DiscoverRight.isComputedForUser();
			_calls.add(Boolean.valueOf(forUser));
			return forUser ? "user" : "system";
		}

		@Override
		public <R, A> R visit(Visitor<R, A> visitor, A arg) {
			throw new UnsupportedOperationException();
		}
	}

	/**
	 * A default method annotated {@link ScriptHidden} is no property and keeps its Java
	 * implementation, also in a sub interface overriding it.
	 */
	public void testHiddenDefaultMethod() throws Exception {
		ScriptImplementationType type = ScriptImplementationType.of(HiddenDefault.class);
		assertEquals(List.of("call", "other"), propertyNames(type));
		assertNull(type.getDescriptor().getProperty("info"));

		HiddenDefault instance = instance(read("<uses hidden-default=\"x -> $x\"/>").getHiddenDefault());
		assertEquals("a", instance.call("a"));
		assertEquals("java", instance.info());

		HiddenDefault other =
			instance(read("<uses><hidden-default call=\"x -> $x\" other=\"script\"/></uses>").getHiddenDefault());
		assertEquals("script", other.other());

		assertEquals(List.of("call", "other"), propertyNames(ScriptImplementationType.of(HiddenDefaultSub.class)));
		HiddenDefaultSub sub = instance(read("<uses hidden-default-sub=\"x -> $x\"/>").getHiddenDefaultSub());
		assertEquals("sub", sub.info());
	}

	/**
	 * A hidden default method cannot be configured.
	 */
	public void testHiddenDefaultMethodNotConfigurable() {
		assertReadFails("<uses><hidden-default call=\"x -> $x\" info=\"'script'\"/></uses>", "info");
	}

	/**
	 * An interface with a hidden abstract method cannot be implemented by a script.
	 */
	public void testHiddenAbstractMethod() {
		try {
			ScriptImplementationType.of(HiddenAbstract.class);
			fail("A hidden abstract method cannot be implemented.");
		} catch (ConfigurationException ex) {
			assertEquals(
				com.top_logic.basic.config.script.I18NConstants.ERROR_HIDDEN_ABSTRACT_SCRIPT_METHOD__INTERFACE_METHOD
					.fill(HiddenAbstract.class.getName(), method(HiddenAbstract.class, "internal")),
				ex.getErrorKey());
		}
		assertReadFails("<uses hidden-abstract=\"x -> $x\"/>", null);
	}

	/**
	 * The script of a method annotated {@link ScriptWithoutSecurity} runs without access checks
	 * whatever the configuration says, the other scripts follow the configuration.
	 */
	public void testForcedWithoutSecurity() throws Exception {
		Forced secured =
			instance(read("<uses><forced forced=\"p -> $p(1)\" normal=\"p -> $p(1)\"/></uses>").getForced());
		assertEquals("system", secured.forced(new SecurityProbe()));
		assertEquals("user", secured.normal(new SecurityProbe()));

		Forced explicit = instance(read(
			"<uses><forced without-security=\"false\" forced=\"p -> $p(1)\" normal=\"p -> $p(1)\"/></uses>")
				.getForced());
		assertEquals("system", explicit.forced(new SecurityProbe()));
		assertEquals("user", explicit.normal(new SecurityProbe()));

		Forced unsecured = instance(read(
			"<uses><forced without-security=\"true\" forced=\"p -> $p(1)\" normal=\"p -> $p(1)\"/></uses>")
				.getForced());
		assertEquals("system", unsecured.forced(new SecurityProbe()));
		assertEquals("system", unsecured.normal(new SecurityProbe()));

		ForcedSub sub = instance(
			read("<uses><forced-sub forced=\"p -> $p(1)\" normal=\"p -> $p(1)\"/></uses>").getForcedSub());
		assertEquals("The annotation holds for overriding declarations.", "system", sub.forced(new SecurityProbe()));
		assertEquals("user", sub.normal(new SecurityProbe()));
	}

	/**
	 * The forced security is not part of the configuration: the option of the configuration stays
	 * the choice of its author.
	 */
	public void testForcedWithoutSecurityNotConfigured() throws Exception {
		Uses uses = read("<uses><forced forced=\"p -> $p(1)\" normal=\"p -> $p(1)\"/></uses>");
		assertFalse(((WithScriptSecurity) uses.getForced()).isWithoutSecurity());
		MethodProperty forced = methodProperty(Forced.class, "forced");
		assertTrue(forced.isWithoutSecurity());
		assertTrue(ScriptImplementation.isWithoutSecurity(Forced.class, forced, false));
		assertFalse(ScriptImplementation.isWithoutSecurity(Forced.class, methodProperty(Forced.class, "normal"), false));
	}

	/**
	 * The script of a method annotated {@link ScriptIntermediateResult} is evaluated with access
	 * checks, on behalf of the current user: only its result is not filtered (see
	 * <code>TestTLScriptSecurity</code> for the result). The option of the configuration still
	 * switches the access checks off.
	 */
	public void testIntermediateResultKeepsAccessChecks() throws Exception {
		Intermediate secured = instance(
			read("<uses><intermediate step=\"p -> $p(1)\" normal=\"p -> $p(1)\"/></uses>").getIntermediate());
		assertEquals("user", secured.step(new SecurityProbe()));
		assertEquals("user", secured.normal(new SecurityProbe()));

		Intermediate unsecured = instance(read(
			"<uses><intermediate without-security=\"true\" step=\"p -> $p(1)\" normal=\"p -> $p(1)\"/></uses>")
				.getIntermediate());
		assertEquals("system", unsecured.step(new SecurityProbe()));
		assertEquals("system", unsecured.normal(new SecurityProbe()));

		MethodProperty step = methodProperty(Intermediate.class, "step");
		assertTrue(step.isIntermediateResult());
		assertFalse(step.isWithoutSecurity());
		assertFalse(methodProperty(Intermediate.class, "normal").isIntermediateResult());
		assertTrue("The annotation holds for overriding declarations.",
			methodProperty(IntermediateSub.class, "step").isIntermediateResult());
		assertEquals("user", instance(
			read("<uses><intermediate-sub step=\"p -> $p(1)\" normal=\"p -> $p(1)\"/></uses>").getIntermediateSub())
				.step(new SecurityProbe()));
	}

	/**
	 * An argument is converted by the {@link ScriptArgumentConverter} annotated to its parameter,
	 * each value of a variable arity parameter separately.
	 */
	public void testArgumentConversion() throws Exception {
		ConvertedArguments instance = instance(read(
			"<uses><converted call=\"x -> y -> toString($x, $y)\" all=\"a -> b -> toString($a, $b)\"/></uses>")
				.getConverted());
		assertEquals("<a>b", instance.call("a", "b"));
		assertEquals("<null>b", instance.call(null, "b"));
		assertEquals("<1><2>", instance.all("context", "1", "2"));

		MethodProperty call = methodProperty(ConvertedArguments.class, "call");
		assertTrue(call.getArgumentConverter(0) instanceof Wrap);
		assertNull("No conversion without annotation.", call.getArgumentConverter(1));
	}

	/**
	 * A method without parameters that declares a format is implemented by a value of that format,
	 * which is converted to the result of the method when the implementation is created.
	 */
	/**
	 * A method without parameters annotated {@link InstanceFormat} is a property taking the
	 * configuration of the instance it returns.
	 */
	public void testInstanceValue() throws Exception {
		ScriptImplementationType type = ScriptImplementationType.of(WithInstance.class);
		MethodProperty order = methodProperty(WithInstance.class, "order");
		assertTrue(type.isValue(order));
		assertSame(Comparator.class, type.getValueType(order));

		WithInstance instance = instance(read("<uses><with-instance call=\"x -> $x\"><order class=\""
			+ ByString.class.getName() + "\"/></with-instance></uses>").getWithInstance());
		assertTrue(instance.order() instanceof ByString);
		assertNull("Java implementation of the default method.",
			instance(read("<uses><with-instance call=\"x -> $x\"/></uses>").getWithInstance()).order());
	}

	public void testFormattedValue() throws Exception {
		ScriptImplementationType type = ScriptImplementationType.of(WithFormat.class);
		MethodProperty names = methodProperty(WithFormat.class, "names");
		assertTrue(type.isValue(names));
		assertSame(List.class, type.getValueType(names));
		PropertyDescriptor property = type.getProperty(names);
		assertTrue(property.getValueProvider() instanceof CommaSeparatedStrings);
		assertTrue("Abstract method.", property.isMandatory());
		assertNotNull(property.getAnnotation(Options.class));
		assertNotNull(property.getAnnotation(Label.class));
		assertNull("Not an annotation of the property.", property.getAnnotation(ScriptConversion.class));

		Uses uses = read("<uses><with-format call=\"x -> $x\" names=\"b, a,b\"/></uses>");
		assertEquals(List.of("b", "a", "b"), uses.getWithFormat().value(property));
		WithFormat instance = instance(uses.getWithFormat());
		assertEquals("Converted by the annotated converter.", new TreeSet<>(Set.of("A", "B")), instance.names());
		assertSame("Converted once.", instance.names(), instance.names());
		assertEquals("Java implementation of the default method.", List.of("default"), instance.plain());

		WithFormat withPlain =
			instance(read("<uses><with-format call=\"x -> $x\" names=\"a\" plain=\"x,y\"/></uses>").getWithFormat());
		assertEquals(List.of("x", "y"), withPlain.plain());
	}

	/**
	 * A value with an annotated format is written and read like a property of a configuration
	 * interface, in XML and JSON.
	 */
	public void testFormattedValueRoundTrip() throws Exception {
		Uses uses = read("<uses><with-format call=\"x -> $x\" names=\"b,a\" plain=\"x,y\"/></uses>");

		StringWriter xml = new StringWriter();
		try (ConfigurationWriter writer = new ConfigurationWriter(xml)) {
			writer.write(ROOT_TAG, Uses.class, uses);
		}
		assertTrue(xml.toString(), xml.toString().contains("names=\"b,a\""));
		assertTrue(xml.toString(), xml.toString().contains("plain=\"x,y\""));
		assertEquals(uses, read(xml.toString()));

		ConfigurationDescriptor staticType = TypedConfiguration.getConfigurationDescriptor(Uses.class);
		StringWriter json = new StringWriter();
		new JsonConfigurationWriter(json).write(staticType, uses);
		Uses copy = (Uses) new JsonConfigurationReader(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			staticType).setSource(CharacterContents.newContent(json.toString())).read();
		assertEquals(json.toString(), uses, copy);
		assertEquals(new TreeSet<>(Set.of("A", "B")), instance(copy.getWithFormat()).names());
	}

	/**
	 * A missing value of an abstract method with a format is a configuration error, and so is a
	 * value its format cannot parse.
	 */
	public void testFormattedValueMandatory() {
		assertReadFails("<uses><with-format call=\"x -> $x\"/></uses>", "names");
	}

	/**
	 * The options annotated to the method are offered by a configuration editor.
	 */
	public void testFormattedValueOptions() throws Exception {
		ScriptImplementationType type = ScriptImplementationType.of(WithFormat.class);
		PropertyDescriptor property = type.getProperty(methodProperty(WithFormat.class, "names"));
		EditorFactory.Config config = ApplicationConfig.getInstance().getConfig(EditorFactory.Config.class);
		EditorFactory editorFactory = new EditorFactory(config, new InitializerIndex());
		var provider = PropertyOptions.optionProvider(editorFactory.formOptions(property));
		assertNotNull("Options of the method.", provider);
		List<Object> options = new ArrayList<>();
		for (Object option : provider.get(type.newConfig())) {
			options.add(option);
		}
		assertEquals(List.of("a", "b", "c"), options);
	}

	/**
	 * A function returned for a functional interface implements that interface. It keeps the
	 * arguments of the call that produced it.
	 */
	public void testFunctionResult() throws Exception {
		ComparatorProvider provider = instance(read(
			"<uses comparator=\"direction -> x -> y -> $direction * compare($x, $y)\"/>").getComparator());
		Comparator<Object> ascending = provider.by(Integer.valueOf(1));
		Comparator<Object> descending = provider.by(Integer.valueOf(-1));
		assertTrue(ascending.compare("a", "b") < 0);
		assertTrue("Each function keeps its own outer argument.", descending.compare("a", "b") > 0);
		assertTrue(ascending.compare("a", "b") < 0);
		assertEquals("Result converted to the return type.", 0, ascending.compare("a", "a"));

		List<String> values = new ArrayList<>(List.of("b", "c", "a"));
		values.sort(descending);
		assertEquals(List.of("c", "b", "a"), values);
		values.sort(descending.reversed());
		assertEquals("Default methods of the interface work.", List.of("a", "b", "c"), values);
		assertTrue(descending.toString(), descending.toString().contains(Comparator.class.getName()));
	}

	/**
	 * A script result that is no function is converted as usual: it must be an implementation of
	 * the returned interface.
	 */
	public void testNonFunctionResult() throws Exception {
		ComparatorProvider none = instance(read("<uses comparator=\"direction -> null\"/>").getComparator());
		assertNull(none.by("x"));

		ComparatorProvider wrong = instance(read("<uses comparator=\"direction -> 'text'\"/>").getComparator());
		try {
			wrong.by("x");
			fail("A string is no comparator.");
		} catch (RuntimeException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("by"));
		}
	}

	/**
	 * A returned function is called like a script configured for its interface (hidden parameters
	 * are not passed) and runs with the access checks of the script that produced it.
	 */
	public void testFunctionResultSecurity() throws Exception {
		FunctionProvider secured =
			instance(read("<uses><functions probe=\"p -> q -> toString($p(1), '/', $q(1))\"/></uses>").getFunctions());
		SecurityProbe outer = new SecurityProbe();
		ProbeFunction function = secured.probe(outer);
		assertEquals("Not evaluated before the function is called.", List.of(), outer._calls);
		assertEquals("user/user", function.run(new SecurityProbe(), "context"));

		FunctionProvider unsecured = instance(read(
			"<uses><functions without-security=\"true\" probe=\"p -> q -> toString($p(1), '/', $q(1))\"/></uses>")
				.getFunctions());
		assertEquals("system/system", unsecured.probe(new SecurityProbe()).run(new SecurityProbe(), "context"));
	}

	/**
	 * A function implementing an interface whose method requires its script to run without access
	 * checks is evaluated without access checks, as is the script producing it.
	 */
	public void testForcedFunctionResult() throws Exception {
		FunctionProvider provider = instance(read("<uses><functions probe=\"p -> q -> $q(1)\""
			+ " forced=\"p -> q -> toString($p(1), '/', $q(1))\"/></uses>").getFunctions());
		assertEquals("system/system", provider.forced(new SecurityProbe()).run(new SecurityProbe()));
		assertEquals("The other scripts follow the configuration.", "user",
			provider.probe(new SecurityProbe()).run(new SecurityProbe(), "context"));
	}

	/**
	 * A function may return a function for a functional interface in turn.
	 */
	public void testNestedFunctionResult() throws Exception {
		FunctionProvider provider = instance(read("<uses><functions probe=\"p -> q -> $q(1)\""
			+ " nested=\"direction -> x -> y -> $direction * compare($x, $y)\"/></uses>").getFunctions());
		assertTrue(provider.nested().by(Integer.valueOf(-1)).compare("a", "b") > 0);
	}

	/**
	 * A script with more parameters than the method passes arguments is a configuration error, in
	 * text form when the configuration is read.
	 */
	public void testTooManyParameters() throws Exception {
		try {
			read("<uses two-arguments=\"x -> context -> y -> $x\"/>");
			fail("Too many parameters.");
		} catch (Throwable ex) {
			String message = messages(ex);
			assertTrue(message, message.contains("call"));
			assertTrue("Expected parameters: " + message, message.contains("(x, y)"));
			assertTrue("Script: " + message, message.contains("x -> context -> y -> $x"));
			assertTrue("Interface: " + message, message.contains(TwoArguments.class.getName()));
		}
	}

	/**
	 * The script of a function with a fixed number of arguments is checked, too.
	 */
	public void testTooManyParametersOfFunction() throws Exception {
		assertEquals("a", instance(read("<uses function=\"x -> $x\"/>").getFunction()).apply("a"));
		assertEquals("c", instance(read("<uses function=\"'c'\"/>").getFunction()).apply("a"));

		try {
			read("<uses function=\"x -> y -> $x\"/>");
			fail("Too many parameters.");
		} catch (Throwable ex) {
			assertTooManyParameters(ex, "x -> y -> $x");
		}

		Uses uses = read("<uses><script-function expression=\"x -> y -> $x\"/></uses>");
		try {
			instance(uses.getScriptFunction());
			fail("Too many parameters.");
		} catch (Throwable ex) {
			assertTooManyParameters(ex, "x -> y -> $x");
		}
		assertEquals("a", instance(read("<uses><script-function expression=\"x -> $x\"/></uses>").getScriptFunction())
			.apply("a"));

		Comparator<Object> comparator = instance(
			read("<uses comparator-function=\"offset -> x -> y -> $x + $offset - $y\"/>").getComparatorFunction())
				.apply(Double.valueOf(10));
		assertTrue("A function returning a function: " + comparator.compare(Double.valueOf(1), Double.valueOf(5)),
			comparator.compare(Double.valueOf(1), Double.valueOf(5)) > 0);
	}

	/**
	 * In element form, the surplus parameters are reported when the implementation is created.
	 */
	public void testTooManyParametersInElementForm() throws Exception {
		Uses uses = read("<uses><two-arguments call=\"x -> context -> y -> $x\"/></uses>");
		try {
			instance(uses.getTwoArguments());
			fail("Too many parameters.");
		} catch (Throwable ex) {
			String message = messages(ex);
			assertTrue("Expected parameters: " + message, message.contains("(x, y)"));
			assertTrue("Script: " + message, message.contains("x -> context -> y -> $x"));
		}
	}

	/**
	 * A script with fewer parameters ignores the surplus arguments, and a method returning a
	 * functional interface accepts the parameters of the returned function.
	 */
	public void testAcceptedParameterCounts() throws Exception {
		assertEquals("a", instance(read("<uses two-arguments=\"x -> $x\"/>").getTwoArguments()).call("a", "c", "b"));
		assertEquals("ab",
			instance(read("<uses two-arguments=\"x -> y -> toString($x, $y)\"/>").getTwoArguments()).call("a", "c",
				"b"));
		assertEquals("constant", instance(read("<uses two-arguments=\"'constant'\"/>").getTwoArguments()).call("a",
			"c", "b"));
		assertNotNull(read("<uses comparator=\"direction -> x -> y -> 0\"/>").getComparator());
	}

	private static List<String> propertyNames(ScriptImplementationType type) {
		List<String> result = new ArrayList<>();
		for (MethodProperty method : type.getMethods()) {
			result.add(method.getPropertyName());
		}
		return result;
	}

	private static MethodProperty methodProperty(Class<?> type, String name) throws ConfigurationException {
		for (MethodProperty method : ScriptImplementationType.of(type).getMethods()) {
			if (method.getMethod().getName().equals(name)) {
				return method;
			}
		}
		throw new AssertionError("No method property: " + name);
	}

	private static String method(Class<?> type, String name) {
		for (java.lang.reflect.Method method : type.getMethods()) {
			if (method.getName().equals(name)) {
				return method.toGenericString();
			}
		}
		throw new AssertionError("No method: " + name);
	}

	private static void assertReadFails(String xml, String expected) {
		Uses uses;
		try {
			uses = read(xml);
		} catch (Throwable ex) {
			if (expected != null) {
				String message = messages(ex);
				assertTrue(message, message.contains(expected));
			}
			return;
		}
		fail("Must not be readable: " + uses);
	}

	private static void assertTooManyParameters(Throwable ex, String script) {
		String message = messages(ex);
		assertTrue(message, message.contains("takes more parameters than the method passes arguments"));
		assertTrue("Script: " + message, message.contains(script));
	}

	private static String messages(Throwable ex) {
		StringBuilder result = new StringBuilder();
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			result.append(cause.getMessage()).append('\n');
		}
		return result.toString();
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
		return suite(TestScriptMechanisms.class);
	}

}
