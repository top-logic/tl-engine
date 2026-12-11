/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config.script;

import java.io.StringWriter;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;

import junit.framework.Test;

import test.com.top_logic.basic.config.AbstractTypedConfigurationTestCase;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.InstanceFormat;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.config.constraint.check.ConstraintChecker;
import com.top_logic.basic.config.json.JsonConfigurationReader;
import com.top_logic.basic.config.json.JsonConfigurationWriter;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.JavaTypeUtil;

/**
 * Test case for {@link MethodReference}: a static method as implementation of a configuration
 * property with a functional interface.
 *
 * <p>
 * The test runs without a {@link ScriptImplementationProvider}: a method reference is a Java
 * implementation that does not depend on scripts.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestMethodReference extends AbstractTypedConfigurationTestCase {

	private static final String METHODS = Methods.class.getName();

	/**
	 * Functional interface with a default method.
	 */
	public interface Fun {
		Object call(Object arg);

		default Object callTwice(Object arg) {
			return call(call(arg));
		}
	}

	/**
	 * Interface with two abstract methods.
	 */
	public interface TwoMethods {
		Object first();

		Object second();
	}

	/**
	 * Functional interface without result.
	 */
	public interface Action {
		void run(String arg);
	}

	/**
	 * Functional interface with primitive types.
	 */
	public interface IntFun {
		int apply(int value);
	}

	/**
	 * Functional interface with a variable arity parameter.
	 */
	public interface Join {
		String join(String separator, Object... parts);
	}

	/**
	 * Functional interface without parameters.
	 */
	public interface Source {
		String get();
	}

	/**
	 * Sub interface of {@link PolymorphicConfiguration} that a {@link MethodReference} cannot be
	 * an instance of.
	 */
	public interface FunConfig extends PolymorphicConfiguration<Fun> {
		// Marker.
	}

	public interface A extends ConfigurationItem {
		String FUN = "fun";

		String LENGTH = "length";

		String INSTANCE = "instance";

		String JAVA_ONLY = "java-only";

		@Name(FUN)
		PolymorphicConfiguration<? extends Fun> getFun();

		void setFun(PolymorphicConfiguration<? extends Fun> value);

		@Name(LENGTH)
		PolymorphicConfiguration<? extends Function<String, Integer>> getLength();

		PolymorphicConfiguration<? extends Function<? super String, ? extends Number>> getWildcard();

		PolymorphicConfiguration<? extends TwoMethods> getTwo();

		PolymorphicConfiguration<? extends Action> getAction();

		PolymorphicConfiguration<? extends IntFun> getIntFun();

		PolymorphicConfiguration<? extends Join> getJoin();

		PolymorphicConfiguration<? extends Source> getSource();

		FunConfig getSpecific();

		@EntryTag(FUN)
		List<PolymorphicConfiguration<? extends Fun>> getFuns();

		@Name(INSTANCE)
		@InstanceFormat
		Fun getInstance();

		@Name(JAVA_ONLY)
		@NoScriptImplementation
		PolymorphicConfiguration<? extends Fun> getJavaOnly();

		@ImplementationClassDefault(JavaFun.class)
		PolymorphicConfiguration<? extends Fun> getWithDefault();

		@ImplementationClassDefault(MethodFun.class)
		PolymorphicConfiguration<? extends Fun> getWithMethodDefault();
	}

	/**
	 * Java implementation of {@link Fun}.
	 */
	public static class JavaFun extends AbstractConfiguredInstance<JavaFun.Config<?>> implements Fun {

		public interface Config<I extends JavaFun> extends PolymorphicConfiguration<I> {
			String getResult();
		}

		public JavaFun(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		public Object call(Object arg) {
			return getConfig().getResult();
		}
	}

	/**
	 * Java implementation of {@link Fun} with a property named like the one of a
	 * {@link MethodReference}.
	 */
	public static class MethodFun extends AbstractConfiguredInstance<MethodFun.Config<?>> implements Fun {

		public interface Config<I extends MethodFun> extends PolymorphicConfiguration<I> {
			String getMethod();
		}

		public MethodFun(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		public Object call(Object arg) {
			return getConfig().getMethod();
		}
	}

	/**
	 * The referenced methods.
	 */
	public static class Methods {

		static final RuntimeException FAILURE = new IllegalStateException("Expected failure.");

		static final List<String> RECORDED = new ArrayList<>();

		public static Object echo(Object arg) {
			return "echo:" + arg;
		}

		public static Object other(Object arg) {
			return "other:" + arg;
		}

		public static Object fail(Object arg) {
			throw FAILURE;
		}

		public static void noResult(Object arg) {
			RECORDED.add("noResult:" + arg);
		}

		public Object notStatic(Object arg) {
			return arg;
		}

		static Object notPublic(Object arg) {
			return arg;
		}

		public static Integer length(String text) {
			return Integer.valueOf(text.length());
		}

		public static int primitiveLength(String text) {
			return text.length();
		}

		public static String name(String text) {
			return text;
		}

		public static Integer objectLength(Object text) {
			return Integer.valueOf(String.valueOf(text).length());
		}

		public static Integer overloaded(String text) {
			return Integer.valueOf(1);
		}

		public static Integer overloaded(Integer number) {
			return Integer.valueOf(2);
		}

		public static Integer overloaded(String first, String second) {
			return Integer.valueOf(3);
		}

		public static String overloaded(List<?> list) {
			return "4";
		}

		public static Integer ambiguous(String text) {
			return Integer.valueOf(1);
		}

		public static Integer ambiguous(CharSequence text) {
			return Integer.valueOf(2);
		}

		public static void record(String arg) {
			RECORDED.add(arg);
		}

		public static String recordWithResult(String arg) {
			RECORDED.add(arg);
			return "dropped";
		}

		public static int twice(int value) {
			return 2 * value;
		}

		public static Integer boxedTwice(Integer value) {
			return Integer.valueOf(2 * value.intValue());
		}

		public static long widened(long value) {
			return value;
		}

		public static String join(String separator, Object[] parts) {
			StringBuilder result = new StringBuilder();
			for (Object part : parts) {
				if (result.length() > 0) {
					result.append(separator);
				}
				result.append(part);
			}
			return result.toString();
		}

		public static String constant() {
			return "constant";
		}
	}

	/**
	 * Class that is not accessible.
	 */
	static class Hidden {
		public static Object echo(Object arg) {
			return arg;
		}
	}

	private ScriptImplementationProvider _installedBefore;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_installedBefore = ScriptImplementations.installProvider(null);
		Methods.RECORDED.clear();
	}

	@Override
	protected void tearDown() throws Exception {
		ScriptImplementations.installProvider(_installedBefore);
		super.tearDown();
	}

	@Override
	protected Map<String, ConfigurationDescriptor> getDescriptors() {
		return createDescriptorMap(A.class);
	}

	public void testAcceptsMethodReference() {
		assertNull(ScriptImplementations.getProvider());
		for (String name : new String[] { A.FUN, A.LENGTH, "wildcard", "action", "int-fun", "join", "source", "funs",
			"instance", A.JAVA_ONLY, "with-default" }) {
			PropertyDescriptor property = getProperty(A.class, name);
			assertTrue(name, ScriptImplementations.acceptsMethodReference(property));
			assertFalse(name, ScriptImplementations.acceptsScript(property));
			assertTrue(name, ScriptImplementations.hasImplementationChoice(property));
		}
		assertFalse("Not functional.", ScriptImplementations.acceptsMethodReference(getProperty(A.class, "two")));
		assertFalse("Specific configuration type.",
			ScriptImplementations.acceptsMethodReference(getProperty(A.class, "specific")));
	}

	public void testIsReference() {
		assertTrue(MethodReference.isReference("a.b.C#m"));
		assertTrue(MethodReference.isReference(" a.b.C$D#m1 "));
		assertTrue("Reported as reference without method name.", MethodReference.isReference("a.b.C#"));
		assertFalse(MethodReference.isReference("a.b.C"));
		assertFalse(MethodReference.isReference("C#m"));
		assertFalse(MethodReference.isReference("a.b.C#m()"));
		assertFalse(MethodReference.isReference("a.b.C#m#n"));
		assertFalse(MethodReference.isReference("x -> $x"));
		assertFalse(ScriptImplementations.isClassName("a.b.C#m"));
	}

	public void testAttribute() throws ConfigurationException {
		A a = readA("<A fun='" + METHODS + "#echo'/>");
		MethodReference.Config<?> config = assertReference(METHODS + "#echo", a.getFun());
		assertEquals(Fun.class, config.getImplementedType());

		Fun fun = getInstance(a.getFun());
		assertTrue(Proxy.isProxyClass(fun.getClass()));
		assertEquals("echo:x", fun.call("x"));
	}

	public void testElement() throws ConfigurationException {
		A a = readA("<A><fun method='" + METHODS + "#echo'/></A>");
		assertReference(METHODS + "#echo", a.getFun());
		assertEquals(readA("<A fun='" + METHODS + "#echo'/>"), a);
		assertEquals("echo:x", ((Fun) getInstance(a.getFun())).call("x"));
	}

	public void testElementText() throws ConfigurationException {
		A a = readA("<A><fun>" + METHODS + "#echo</fun></A>");
		assertReference(METHODS + "#echo", a.getFun());
	}

	public void testExplicitClass() throws ConfigurationException {
		A a = readA("<A><fun class='" + MethodReference.class.getName() + "' method='" + METHODS
			+ "#echo' implemented-type='" + Fun.class.getName() + "'/></A>");
		assertEquals(readA("<A fun='" + METHODS + "#echo'/>"), a);
	}

	public void testList() throws Exception {
		A a = readA("<A><funs><fun method='" + METHODS + "#echo'/><fun class='" + JavaFun.class.getName()
			+ "' result='r'/><fun method='" + METHODS + "#other'/></funs></A>");
		assertEquals(3, a.getFuns().size());
		assertReference(METHODS + "#echo", a.getFuns().get(0));
		assertReference(METHODS + "#other", a.getFuns().get(2));
		assertEquals("other:x", ((Fun) getInstance(a.getFuns().get(2))).call("x"));

		String xml = toXML(a);
		assertTrue(xml, xml.contains("<fun method=\"" + METHODS + "#echo\""));
		assertFalse("Type implied by the property: " + xml, xml.contains(MethodReference.class.getName()));
		assertFalse("Implemented type implied by the property: " + xml,
			xml.contains(WithImplementedType.IMPLEMENTED_TYPE));
		assertEquals(a, fromXML(xml));
	}

	public void testInstanceValued() throws Exception {
		A a = readA("<A instance='" + METHODS + "#echo'/>");
		Fun fun = a.getInstance();
		assertEquals("echo:x", fun.call("x"));
		assertReference(METHODS + "#echo", (PolymorphicConfiguration<?>) ((ConfiguredInstance<?>) fun).getConfig());

		String xml = toXML(a);
		assertTrue(xml, xml.contains("instance=\"" + METHODS + "#echo\""));
		assertEquals(a, fromXML(xml));
	}

	/**
	 * Implementation of {@link Fun} without configuration.
	 */
	public static class PlainFun implements Fun {
		@Override
		public Object call(Object arg) {
			return arg;
		}
	}

	public void testFillValuesOfInstanceValuedProperty() throws Exception {
		A a = TypedConfiguration.newConfigItem(A.class);
		TypedConfiguration.fillValues(a, Map.of(A.INSTANCE, METHODS + "#echo").entrySet());
		assertEquals("echo:x", a.getInstance().call("x"));

		TypedConfiguration.fillValues(a, Map.of(A.INSTANCE, PlainFun.class.getName()).entrySet());
		assertTrue(a.getInstance() instanceof PlainFun);
	}

	public void testXmlRoundTrip() throws Exception {
		A a = readA("<A fun='" + METHODS + "#echo' length='" + METHODS + "#length'>"
			+ "<java-only method='" + METHODS + "#other'/>"
			+ "<with-default result='r'/>"
			+ "</A>");
		String xml = toXML(a);
		assertTrue("Written as attribute: " + xml, xml.contains("fun=\"" + METHODS + "#echo\""));
		assertTrue("Written as attribute: " + xml, xml.contains("length=\"" + METHODS + "#length\""));
		assertTrue("Written as attribute: " + xml, xml.contains("java-only=\"" + METHODS + "#other\""));
		assertFalse(xml, xml.contains(WithImplementedType.IMPLEMENTED_TYPE));

		A copy = (A) fromXML(xml);
		assertEquals(a, copy);
		assertReference(METHODS + "#length", copy.getLength());
		assertEquals(JavaTypeUtil.newParameterizedType(Function.class, String.class, Integer.class),
			((MethodReference.Config<?>) copy.getLength()).getImplementedType());
	}

	public void testXmlRoundTripForeignType() throws Exception {
		A a = create(A.class);
		a.setFun(reference(Function.class, METHODS + "#echo"));
		String xml = toXML(a);
		assertTrue("A reference for another type is written completely: " + xml,
			xml.contains(WithImplementedType.IMPLEMENTED_TYPE));
		assertEquals(a, fromXML(xml));
	}

	public void testJsonRoundTrip() throws Exception {
		A a = readA("<A fun='" + METHODS + "#echo'><funs><fun method='" + METHODS + "#other'/></funs></A>");
		ConfigurationDescriptor staticType = TypedConfiguration.getConfigurationDescriptor(A.class);
		StringWriter buffer = new StringWriter();
		new JsonConfigurationWriter(buffer).write(staticType, a);
		String json = buffer.toString();
		assertTrue(json, json.contains("\"" + METHODS + "#echo\""));
		assertFalse("Type implied by the property: " + json, json.contains(MethodReference.class.getName()));
		assertFalse(json, json.contains(WithImplementedType.IMPLEMENTED_TYPE));

		A copy = readJson(json);
		assertEquals(a, copy);
		assertReference(METHODS + "#echo", copy.getFun());
		assertReference(METHODS + "#other", copy.getFuns().get(0));
	}

	public void testJsonObject() throws Exception {
		A a = readJson("{\"fun\": {\"method\": \"" + METHODS + "#echo\"}, \"length\": \"" + METHODS + "#length\"}");
		assertEquals(readA("<A fun='" + METHODS + "#echo' length='" + METHODS + "#length'/>"), a);
	}

	private A readA(String xml) throws ConfigurationException {
		return read(xml);
	}

	private A readJson(String json) throws ConfigurationException {
		ConfigurationDescriptor staticType = TypedConfiguration.getConfigurationDescriptor(A.class);
		return (A) new JsonConfigurationReader(context, staticType).setSource(CharacterContents.newContent(json))
			.read();
	}

	public void testGenericPropertyType() throws ConfigurationException {
		A a = readA("<A length='" + METHODS + "#length'/>");
		Function<String, Integer> length = getInstance(a.getLength());
		assertEquals(Integer.valueOf(3), length.apply("abc"));

		A general = readA("<A length='" + METHODS + "#objectLength'/>");
		assertEquals(Integer.valueOf(3), getInstance(general.getLength()).apply("abc"));

		assertIllegalXml("The result type does not fit the type argument.",
			"<A length='" + METHODS + "#name'/>",
			Pattern.compile("matches the expected signature: static java\\.lang\\.Integer name\\(java\\.lang\\.String\\)"
				+ ".*Methods with this name: public static java\\.lang\\.String name\\(java\\.lang\\.String\\)"),
			A.class);
		assertIllegalXml("The parameter type does not accept the type argument.",
			"<A length='" + METHODS + "#boxedTwice'/>", Pattern.compile("matches the expected signature"), A.class);
	}

	public void testWildcardPropertyType() throws ConfigurationException {
		A a = readA("<A wildcard='" + METHODS + "#length'/>");
		Function<? super String, ? extends Number> length = getInstance(a.getWildcard());
		assertEquals(Integer.valueOf(3), length.apply("abc"));
	}

	public void testBoxing() throws ConfigurationException {
		A primitiveResult = readA("<A length='" + METHODS + "#primitiveLength'/>");
		assertEquals(Integer.valueOf(3), getInstance(primitiveResult.getLength()).apply("abc"));

		A primitive = readA("<A int-fun='" + METHODS + "#twice'/>");
		assertEquals(42, ((IntFun) getInstance(primitive.getIntFun())).apply(21));

		A boxed = readA("<A int-fun='" + METHODS + "#boxedTwice'/>");
		assertEquals(42, ((IntFun) getInstance(boxed.getIntFun())).apply(21));

		assertIllegalXml("No widening of a primitive type.", "<A int-fun='" + METHODS + "#widened'/>",
			Pattern.compile("matches the expected signature: static int widened\\(int\\)"), A.class);
	}

	public void testOverloadResolvedBySignature() throws ConfigurationException {
		A a = readA("<A length='" + METHODS + "#overloaded'/>");
		assertEquals(Integer.valueOf(1), getInstance(a.getLength()).apply("abc"));
	}

	public void testAmbiguous() {
		assertIllegalXml("Several matching methods.", "<A length='" + METHODS + "#ambiguous'/>",
			Pattern.compile("is ambiguous: The class " + Pattern.quote(METHODS)
				+ " has several public static methods matching the expected signature: "
				+ "static java\\.lang\\.Integer ambiguous\\(java\\.lang\\.String\\)\\. Candidates: .*"
				+ "ambiguous\\(java\\.lang\\.CharSequence\\)"),
			A.class);
	}

	public void testNoMatch() {
		assertIllegalXml("No method with that name.", "<A fun='" + METHODS + "#missing'/>",
			Pattern.compile("The class " + Pattern.quote(METHODS) + " has no method 'missing'\\. Expected is a public "
				+ "static method with the signature: static java\\.lang\\.Object missing\\(java\\.lang\\.Object\\)"),
			A.class);
		assertIllegalXml("Wrong number of parameters.", "<A fun='" + METHODS + "#constant'/>",
			Pattern.compile("matches the expected signature"), A.class);
		assertIllegalXml("No result.", "<A fun='" + METHODS + "#noResult'/>",
			Pattern.compile("Methods with this name: public static void noResult\\(java\\.lang\\.Object\\)"),
			A.class);
	}

	public void testNotStaticNotPublic() {
		assertIllegalXml("Not static.", "<A fun='" + METHODS + "#notStatic'/>",
			Pattern.compile("Methods with this name: public java\\.lang\\.Object notStatic"), A.class);
		assertIllegalXml("Not public.", "<A fun='" + METHODS + "#notPublic'/>",
			Pattern.compile("Methods with this name: static java\\.lang\\.Object notPublic"), A.class);
		assertIllegalXml("Class not public.", "<A fun='" + Hidden.class.getName() + "#echo'/>",
			Pattern.compile("public static method of a public class"), A.class);
	}

	public void testUnknownClass() {
		assertIllegalXml("Unknown class.", "<A fun='no.such.Clazz#echo'/>",
			Pattern.compile("The class 'no\\.such\\.Clazz' of the method reference 'no\\.such\\.Clazz#echo' does not"
				+ " exist"),
			A.class);
	}

	public void testMalformedReference() throws ConfigurationException {
		assertIllegalXml("No method name.", "<A fun='" + METHODS + "#'/>",
			Pattern.compile("is no reference to a static method"), A.class);

		// The context has seen the error of the failed read.
		initDefaultTest();
		assertInstantiationFails("<A><fun method='" + METHODS + "'/></A>", "is no reference to a static method");
		assertInstantiationFails("<A><fun method='" + METHODS + "#'/></A>", "is no reference to a static method");
		assertInstantiationFails("<A><fun method='no.such.Clazz#echo'/></A>", "does not exist");
		assertInstantiationFails("<A>\n<fun method='" + METHODS + "#missing'/></A>", "has no method 'missing'");
	}

	/**
	 * A reference in element form is resolved when it is instantiated, the error names the location
	 * of the configuration.
	 */
	private void assertInstantiationFails(String xml, String expected) throws ConfigurationException {
		A a = readA(xml);
		try {
			getInstance(a.getFun());
		} catch (RuntimeException | AssertionError ex) {
			String messages = messages(ex);
			assertTrue(messages, messages.contains(expected));
			assertTrue("Location: " + messages, messages.contains("line " + a.getFun().location().getLine()));
			return;
		}
		fail("Must not be instantiated: " + xml);
	}

	private static String messages(Throwable ex) {
		StringBuilder messages = new StringBuilder();
		for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
			messages.append(cause.getMessage()).append('\n');
		}
		return messages.toString();
	}

	public void testDefaultMethod() throws ConfigurationException {
		A a = readA("<A fun='" + METHODS + "#echo'/>");
		Fun fun = getInstance(a.getFun());
		assertEquals("echo:echo:x", fun.callTwice("x"));
	}

	public void testNoScriptImplementationProperty() throws ConfigurationException {
		A a = readA("<A java-only='" + METHODS + "#echo'/>");
		assertEquals("echo:x", ((Fun) getInstance(a.getJavaOnly())).call("x"));

		assertIllegalXml("Still no script.", "<A java-only='x -> $x'/>",
			Pattern.compile("Property 'java-only' accepts no script, only an implementation class or a static method"),
			A.class);
	}

	public void testNotFunctional() {
		assertIllegalXml("Interface with two methods.", "<A two='" + METHODS + "#echo'/>",
			Pattern.compile("The property 'two' accepts no reference to a static method"), A.class);
		assertIllegalXml("Interface with two methods.", "<A><two method='" + METHODS + "#echo'/></A>",
			Pattern.compile("method"), A.class);
		assertIllegalXml("Specific configuration type.", "<A specific='" + METHODS + "#echo'/>",
			Pattern.compile("The property 'specific' accepts no reference to a static method"), A.class);

		try {
			getInstance(reference(TwoMethods.class, METHODS + "#echo"));
			fail("No functional interface.");
		} catch (RuntimeException | AssertionError ex) {
			String messages = messages(ex);
			assertTrue(messages, messages.contains("only an interface with exactly one abstract method"));
		}
	}

	public void testNoImplementedType() {
		try {
			getInstance(reference(null, METHODS + "#echo"));
			fail("Unknown interface.");
		} catch (RuntimeException | AssertionError ex) {
			String messages = messages(ex);
			assertTrue(messages, messages.contains("implements is unknown"));
		}
	}

	public void testEqualsAndHashCode() throws ConfigurationException {
		Fun first = getInstance(readA("<A fun='" + METHODS + "#echo'/>").getFun());
		Fun second = getInstance((readA("<A><fun method='" + METHODS + "#echo'/></A>")).getFun());
		Fun other = getInstance(readA("<A fun='" + METHODS + "#other'/>").getFun());

		assertNotSame(first, second);
		assertEquals(first, second);
		assertEquals(first.hashCode(), second.hashCode());
		assertEquals(first, first);
		assertFalse(first.equals(other));
		assertFalse(first.equals(null));
		assertFalse(first.equals("echo"));
		assertEquals(METHODS + "#echo", first.toString());
	}

	public void testExceptionPropagation() throws ConfigurationException {
		Fun fun = getInstance(readA("<A fun='" + METHODS + "#fail'/>").getFun());
		try {
			fun.call("x");
			fail("Expected failure.");
		} catch (IllegalStateException ex) {
			assertSame(Methods.FAILURE, ex);
		}
	}

	public void testVoid() throws ConfigurationException {
		Action action = getInstance(readA("<A action='" + METHODS + "#record'/>").getAction());
		action.run("a");
		Action withResult = getInstance(readA("<A action='" + METHODS + "#recordWithResult'/>").getAction());
		withResult.run("b");
		assertEquals(List.of("a", "b"), Methods.RECORDED);
	}

	public void testVarArgs() throws ConfigurationException {
		Join join = getInstance(readA("<A join='" + METHODS + "#join'/>").getJoin());
		assertEquals("a-b-c", join.join("-", "a", "b", "c"));
		assertEquals("", join.join("-"));
	}

	public void testNoArguments() throws ConfigurationException {
		Source source = getInstance(readA("<A source='" + METHODS + "#constant'/>").getSource());
		assertEquals("constant", source.get());
	}

	public void testDefaultImplementationClass() throws Exception {
		A a = readA("<A><with-default method='" + METHODS + "#echo'/></A>");
		assertReference(METHODS + "#echo", a.getWithDefault());

		A java = readA("<A><with-default result='r'/><with-method-default method='m'/></A>");
		assertTrue(java.getWithDefault() instanceof JavaFun.Config<?>);
		assertTrue("The property of the default implementation takes precedence.",
			java.getWithMethodDefault() instanceof MethodFun.Config<?>);

		A reference = readA("<A with-method-default='" + METHODS + "#echo'/>");
		assertReference(METHODS + "#echo", reference.getWithMethodDefault());
		A copy = (A) throughXML(reference);
		assertEquals(reference, copy);
	}

	public void testEditorConfig() throws Exception {
		PropertyDescriptor property = getProperty(A.class, A.LENGTH);
		MethodReference.Config<?> config = ScriptImplementations.createMethodConfig(property);
		assertEquals(MethodReference.class, config.getImplementationClass());
		assertEquals(ScriptImplementations.getImplementedType(property), config.getImplementedType());
		assertNull(ScriptImplementations.createMethodConfig(getProperty(A.class, "two")));

		config.setMethod(METHODS + "#name");
		ConstraintChecker checker = new ConstraintChecker();
		checker.check(config);
		assertEquals(checker.getFailures().toString(), 1, checker.getFailures().size());

		config.setMethod(METHODS + "#length");
		checker = new ConstraintChecker();
		checker.check(config);
		assertEquals(checker.getFailures().toString(), 0, checker.getFailures().size());
		assertTrue(ScriptImplementations.isMethodReference(property, config));
	}

	private static MethodReference.Config<?> assertReference(String expected, PolymorphicConfiguration<?> config) {
		assertTrue(String.valueOf(config), config instanceof MethodReference.Config<?>);
		MethodReference.Config<?> result = (MethodReference.Config<?>) config;
		assertEquals(MethodReference.class, result.getImplementationClass());
		assertEquals(expected, result.getMethod());
		return result;
	}

	@SuppressWarnings("unchecked")
	private static <T> PolymorphicConfiguration<T> reference(Class<?> implementedType, String reference) {
		return (PolymorphicConfiguration<T>) MethodReference.newConfig(implementedType, reference);
	}

	public static Test suite() {
		return suite(TestMethodReference.class);
	}

}
