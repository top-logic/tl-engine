/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.config.script;

import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.lang.reflect.Type;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestSetup;

import com.top_logic.basic.config.AbstractConfigurationValueProvider;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.ConfigBuilder;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationValueProvider;
import com.top_logic.basic.config.ConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.InstanceFormat;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.config.json.JsonConfigurationReader;
import com.top_logic.basic.config.json.JsonConfigurationWriter;
import com.top_logic.basic.config.script.MethodReference;
import com.top_logic.basic.config.script.NoScriptImplementation;
import com.top_logic.basic.config.script.ScriptImplementationProvider;
import com.top_logic.basic.config.script.ScriptImplementations;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.JavaTypeUtil;
import test.com.top_logic.basic.config.AbstractTypedConfigurationTestCase;

/**
 * Test case for configuration properties that are implemented either in Java or by a script of a
 * {@link ScriptImplementationProvider}.
 *
 * <p>
 * The test installs the {@link StubProvider} that implements interfaces declared in this test by
 * returning the script text from each method.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@SuppressWarnings("javadoc")
public class TestScriptImplementation extends AbstractTypedConfigurationTestCase {

	private static final String JAVA_FUN = JavaFun.class.getName();

	private static final String SERVICE_FILE = "META-INF/services/" + ScriptImplementationProvider.class.getName();

	/**
	 * Functional interface implemented in Java or by script.
	 */
	public interface Fun {
		Object call(Object arg);

		default Object callTwice(Object arg) {
			return call(call(arg));
		}

		@Override
		String toString();
	}

	/**
	 * Interface with two abstract methods.
	 */
	public interface TwoMethods {
		Object first();

		Object second();
	}

	/**
	 * Sub interface of {@link PolymorphicConfiguration} that the {@link StubProvider} supports.
	 */
	public interface FunConfig extends PolymorphicConfiguration<Fun> {
		// Marker.
	}

	/**
	 * Sub interface of {@link PolymorphicConfiguration} that the {@link StubProvider} does not
	 * support.
	 */
	public interface OtherFunConfig extends PolymorphicConfiguration<Fun> {
		// Marker.
	}

	public interface A extends ConfigurationItem {
		String FUN = "fun";

		@Name(FUN)
		PolymorphicConfiguration<? extends Fun> getFun();

		void setFun(PolymorphicConfiguration<? extends Fun> value);

		PolymorphicConfiguration<? extends Fun> getWildcard();

		void setWildcard(PolymorphicConfiguration<? extends Fun> value);

		FunConfig getKnown();

		void setKnown(FunConfig value);

		OtherFunConfig getOther();

		PolymorphicConfiguration<? extends TwoMethods> getTwo();

		void setTwo(PolymorphicConfiguration<? extends TwoMethods> value);

		@ImplementationClassDefault(JavaFun.class)
		PolymorphicConfiguration<? extends Fun> getWithDefault();

		@EntryTag(FUN)
		List<PolymorphicConfiguration<? extends Fun>> getFuns();

		String INSTANCE = "instance";

		@Name(INSTANCE)
		@InstanceFormat
		Fun getInstance();

		void setInstance(Fun value);

		@InstanceFormat
		@EntryTag(FUN)
		List<Fun> getInstances();

		@InstanceFormat
		JavaFun getJavaInstance();

		@Format(ResultsFormat.class)
		@EntryTag(FUN)
		List<PolymorphicConfiguration<? extends Fun>> getFormattedFuns();

		@Format(ResultFormat.class)
		PolymorphicConfiguration<? extends Fun> getFormattedFun();
	}

	/**
	 * Short form of a list of {@link JavaFun}s: their results, separated by commas.
	 */
	public static class ResultsFormat
			extends AbstractConfigurationValueProvider<List<PolymorphicConfiguration<? extends Fun>>> {

		/** Singleton {@link ResultsFormat} instance. */
		public static final ResultsFormat INSTANCE = new ResultsFormat();

		private ResultsFormat() {
			super(List.class);
		}

		@Override
		protected List<PolymorphicConfiguration<? extends Fun>> getValueNonEmpty(String propertyName,
				CharSequence propertyValue) throws ConfigurationException {
			List<PolymorphicConfiguration<? extends Fun>> result = new ArrayList<>();
			for (String part : propertyValue.toString().split(",")) {
				result.add(ResultFormat.INSTANCE.getValue(propertyName, part.trim()));
			}
			return result;
		}

		@Override
		protected String getSpecificationNonNull(List<PolymorphicConfiguration<? extends Fun>> configValue) {
			return configValue.stream().map(ResultFormat.INSTANCE::getSpecification)
				.collect(Collectors.joining(","));
		}

		@Override
		protected List<PolymorphicConfiguration<? extends Fun>> getValueEmpty(String propertyName) {
			return new ArrayList<>();
		}

		@Override
		public List<PolymorphicConfiguration<? extends Fun>> defaultValue() {
			return new ArrayList<>();
		}
	}

	/**
	 * Short form of a {@link JavaFun}: its result.
	 */
	public static class ResultFormat extends AbstractConfigurationValueProvider<PolymorphicConfiguration<? extends Fun>> {

		/** Singleton {@link ResultFormat} instance. */
		public static final ResultFormat INSTANCE = new ResultFormat();

		private ResultFormat() {
			super(PolymorphicConfiguration.class);
		}

		@Override
		protected PolymorphicConfiguration<? extends Fun> getValueNonEmpty(String propertyName,
				CharSequence propertyValue) throws ConfigurationException {
			@SuppressWarnings("unchecked")
			JavaFun.Config<JavaFun> result = TypedConfiguration.newConfigItem(JavaFun.Config.class);
			result.setImplementationClass(JavaFun.class);
			result.setResult(propertyValue.toString());
			return result;
		}

		@Override
		protected String getSpecificationNonNull(PolymorphicConfiguration<? extends Fun> configValue) {
			return ((JavaFun.Config<?>) configValue).getResult();
		}
	}

	/**
	 * Interface that must not be implemented by a script.
	 */
	@NoScriptImplementation
	public interface JavaOnly {
		Object call(Object arg);
	}

	/**
	 * Sub interface of an interface that must not be implemented by a script.
	 */
	public interface JavaOnlySub extends JavaOnly {
		// Inherits the exclusion.
	}

	/**
	 * Properties of interfaces that must not be implemented by a script.
	 */
	public interface B extends ConfigurationItem {
		String JAVA_ONLY = "java-only";

		String JAVA_ONLY_SUB = "java-only-sub";

		String JAVA_ONLY_LIST = "java-only-list";

		String JAVA_ONLY_INSTANCE = "java-only-instance";

		String EXCLUDED_PROPERTY = "excluded-property";

		@Name(JAVA_ONLY)
		PolymorphicConfiguration<? extends JavaOnly> getJavaOnly();

		@Name(JAVA_ONLY_SUB)
		PolymorphicConfiguration<? extends JavaOnlySub> getJavaOnlySub();

		@Name(JAVA_ONLY_LIST)
		List<PolymorphicConfiguration<? extends JavaOnly>> getJavaOnlyList();

		@Name(JAVA_ONLY_INSTANCE)
		@InstanceFormat
		JavaOnlySub getJavaOnlyInstance();

		PolymorphicConfiguration<? extends Fun> getFun();

		@Name(EXCLUDED_PROPERTY)
		@NoScriptImplementation
		PolymorphicConfiguration<? extends Fun> getExcludedProperty();
	}

	/**
	 * Property type declared before any provider is installed.
	 */
	public interface WithoutProvider extends ConfigurationItem {
		PolymorphicConfiguration<? extends Fun> getFun();
	}

	/**
	 * Java implementation of {@link Fun}.
	 */
	public static class JavaFun extends AbstractConfiguredInstance<JavaFun.Config<?>> implements Fun {

		public interface Config<I extends JavaFun> extends PolymorphicConfiguration<I> {
			String getResult();

			void setResult(String value);

			int getCount();

			void setCount(int value);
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
	 * Implementation of {@link Fun} that is not created from a configuration.
	 */
	public static class PlainFun implements Fun {
		@Override
		public Object call(Object arg) {
			return "plain";
		}
	}

	/**
	 * Script implementation of the {@link StubProvider}.
	 */
	public static final class StubScript {

		public interface Config<T> extends PolymorphicConfiguration<T> {

			String TEXT = "text";

			String INTERFACE = "interface";

			@Override
			@ClassDefault(StubScript.class)
			Class<? extends T> getImplementationClass();

			@Name(TEXT)
			String getText();

			void setText(String value);

			@Name(INTERFACE)
			Class<?> getInterface();

			void setInterface(Class<?> value);
		}

		/**
		 * Script configuration for {@link FunConfig} properties.
		 */
		public interface FunScript extends Config<Fun>, FunConfig {
			// Combination.
		}

		private StubScript() {
			// Factory only.
		}

		/**
		 * Creates a proxy of {@link Config#getInterface()} whose methods return
		 * {@link Config#getText()}.
		 */
		public static Object newInstance(InstantiationContext context, Config<?> config) {
			Class<?> type = config.getInterface();
			return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type, ConfiguredInstance.class },
				(proxy, method, args) -> invoke(config, proxy, method, args));
		}

		private static Object invoke(Config<?> config, Object proxy, Method method, Object[] args)
				throws Throwable {
			if (method.getDeclaringClass() == ConfiguredInstance.class) {
				return config;
			}
			if (method.isDefault()) {
				return java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, args);
			}
			switch (method.getName()) {
				case "equals":
					return proxy == args[0];
				case "hashCode":
					return System.identityHashCode(proxy);
				case "toString":
					return "script(" + config.getText() + ")";
				default:
					return config.getText();
			}
		}
	}

	/**
	 * {@link ScriptImplementationProvider} for interfaces declared in
	 * {@link TestScriptImplementation}.
	 */
	public static class StubProvider implements ScriptImplementationProvider {

		@Override
		public boolean supports(PropertyDescriptor property) {
			Class<?> type = ScriptImplementations.getValueConfigType(property);
			return (type == PolymorphicConfiguration.class || type == FunConfig.class)
				&& property.getInstanceType().getEnclosingClass() == TestScriptImplementation.class;
		}

		@Override
		public PolymorphicConfiguration<?> parse(PropertyDescriptor property, CharSequence text)
				throws ConfigurationException {
			Class<?> configType = ScriptImplementations.getValueConfigType(property) == FunConfig.class
				? StubScript.FunScript.class : StubScript.Config.class;
			StubScript.Config<?> result = (StubScript.Config<?>) TypedConfiguration.newConfigItem(
				configType.asSubclass(ConfigurationItem.class));
			result.setText(text.toString());
			result.setInterface(property.getInstanceType());
			return result;
		}

		@Override
		public boolean isScript(PolymorphicConfiguration<?> config) {
			return config instanceof StubScript.Config<?>;
		}

		@Override
		public String getSpecification(PolymorphicConfiguration<?> config) {
			return ((StubScript.Config<?>) config).getText();
		}

		@Override
		public ConfigBuilder createScriptBuilder(PropertyDescriptor property) throws ConfigurationException {
			ConfigBuilder result = TypedConfiguration.createConfigBuilder(StubScript.Config.class);
			result.update(result.descriptor().getProperty(StubScript.Config.INTERFACE), property.getInstanceType());
			return result;
		}

		@Override
		public PolymorphicConfiguration<?> createScriptConfig(PropertyDescriptor property)
				throws ConfigurationException {
			return parse(property, "");
		}
	}

	/**
	 * A second provider for testing that at most one provider may be registered.
	 */
	public static class OtherStubProvider extends StubProvider {
		// Second registration.
	}

	private ScriptImplementationProvider _installedBefore;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_installedBefore = ScriptImplementations.installProvider(new StubProvider());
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

	public void testAcceptsScript() {
		assertTrue(ScriptImplementations.acceptsScript(getProperty(A.class, A.FUN)));
		assertTrue(ScriptImplementations.acceptsScript(getProperty(A.class, "wildcard")));
		assertTrue(ScriptImplementations.acceptsScript(getProperty(A.class, "known")));
		assertTrue(ScriptImplementations.acceptsScript(getProperty(A.class, "two")));
		assertFalse(ScriptImplementations.acceptsScript(getProperty(A.class, "other")));

		assertNotNull("Functional interface has a text form.", getProperty(A.class, A.FUN).getValueProvider());
		assertNull("Unsupported property type.", getProperty(A.class, "other").getValueProvider());
		assertNull("No text form for interfaces with more than one method.",
			getProperty(A.class, "two").getValueProvider());
	}

	public void testCreateScriptConfig() throws ConfigurationException {
		PolymorphicConfiguration<?> script = ScriptImplementations.createScriptConfig(getProperty(A.class, A.FUN));
		assertTrue(script instanceof StubScript.Config<?>);
		assertEquals("", ((StubScript.Config<?>) script).getText());
		assertNull("Unsupported property type.",
			ScriptImplementations.createScriptConfig(getProperty(A.class, "other")));
		assertNull(ScriptImplementations.createScriptConfig(null));
	}

	public void testClassNameAttribute() throws ConfigurationException {
		A a = read("<A fun='" + JAVA_FUN + "'/>");
		assertJava(a.getFun());
	}

	public void testClassAttributeUnchanged() throws ConfigurationException {
		A a = read("<A><fun class='" + JAVA_FUN + "' result='r1' count='2'/></A>");
		JavaFun.Config<?> config = assertJava(a.getFun());
		assertEquals("r1", config.getResult());
		assertEquals(2, config.getCount());
		assertEquals("r1", getInstance(a.getFun()).call(null));
	}

	public void testBaseConfigMergeElement() throws ConfigurationException {
		A a = read(
			"<A><fun class='" + JAVA_FUN + "' result='r1' count='2'/></A>",
			"<A><fun result='r2'/></A>");
		JavaFun.Config<?> config = assertJava(a.getFun());
		assertEquals("r2", config.getResult());
		assertEquals(2, config.getCount());
	}

	public void testBaseConfigMergeClassAttribute() throws ConfigurationException {
		A a = read(
			"<A><fun class='" + JAVA_FUN + "' result='r1' count='2'/></A>",
			"<A fun='" + JAVA_FUN + "'/>");
		JavaFun.Config<?> config = assertJava(a.getFun());
		assertEquals("r1", config.getResult());
		assertEquals(2, config.getCount());
	}

	public void testScriptOverridesJava() throws ConfigurationException {
		A a = read(
			"<A><fun class='" + JAVA_FUN + "' result='r1'/></A>",
			"<A fun='x -> 42'/>");
		assertScript("x -> 42", a.getFun());
	}

	public void testNoScriptImplementation() throws ConfigurationException {
		assertFalse(ScriptImplementations.isScriptImplementable(JavaOnly.class));
		assertFalse("The exclusion holds for sub interfaces.",
			ScriptImplementations.isScriptImplementable(JavaOnlySub.class));
		assertSame(JavaOnly.class, ScriptImplementations.getScriptExclusion(JavaOnlySub.class));
		assertTrue(ScriptImplementations.isScriptImplementable(Fun.class));

		for (String name : new String[] { B.JAVA_ONLY, B.JAVA_ONLY_SUB, B.JAVA_ONLY_LIST, B.JAVA_ONLY_INSTANCE }) {
			PropertyDescriptor property = getProperty(B.class, name);
			assertFalse(name, ScriptImplementations.acceptsScript(property));
			assertTrue("A static method is a Java implementation: " + name,
				ScriptImplementations.acceptsMethodReference(property));
			if (property.getValueProvider() != null) {
				assertFalse("No text form of a script: " + name,
					property.getValueProvider().isLegalValue(new StubProvider().parse(property, "x -> 42")));
			}
			try {
				assertNull("No script to edit: " + name, ScriptImplementations.createScriptConfig(property));
			} catch (ConfigurationException ex) {
				fail("No script configuration is created: " + ex.getMessage());
			}
		}
		assertTrue("An unmarked interface is not affected.",
			ScriptImplementations.acceptsScript(getProperty(B.class, "fun")));
	}

	public void testNoScriptImplementationRejectsScriptAttribute() {
		Pattern error = Pattern.compile("Property 'java-only' accepts no script, only an implementation class or a static method: "
			+ "the interface '" + Pattern.quote(JavaOnly.class.getName()) + "' cannot be implemented by a script");
		assertIllegalXml("Script in attribute form.", "<B java-only='x -> 42'/>", error, B.class);
		assertIllegalXml("Script as element text.", "<B><java-only>x -> 42</java-only></B>", error, B.class);
	}

	public void testNoScriptImplementationRejectsScriptElement() {
		assertIllegalXml("Script in element form.", "<B><java-only text='x -> 42'/></B>",
			Pattern.compile("has no property 'text'.*Property 'java-only' accepts no script"), B.class);
		assertIllegalXml("Script as list entry.", "<B><java-only-list><entry text='x'/></java-only-list></B>",
			Pattern.compile("Property 'java-only-list' accepts no script"), B.class);
	}

	public void testNoScriptImplementationOfSubInterface() {
		Pattern error = Pattern.compile("accepts no script, only an implementation class or a static method: the interface '"
			+ Pattern.quote(JavaOnlySub.class.getName()) + "' cannot be implemented by a script \\(it extends '"
			+ Pattern.quote(JavaOnly.class.getName()) + "'\\)");
		assertIllegalXml("Script for a sub interface.", "<B java-only-sub='x -> 42'/>", error, B.class);
		assertIllegalXml("Script for an instance of a sub interface.",
			"<B><java-only-instance text='x -> 42'/></B>", error, B.class);
	}

	/**
	 * A property annotated {@link NoScriptImplementation} accepts no script, although its interface
	 * can be implemented by one.
	 */
	public void testNoScriptImplementationOfProperty() throws ConfigurationException {
		PropertyDescriptor property = getProperty(B.class, B.EXCLUDED_PROPERTY);
		assertFalse(ScriptImplementations.acceptsScript(property));
		assertTrue(ScriptImplementations.acceptsMethodReference(property));
		assertNull(ScriptImplementations.createScriptConfig(property));
		assertTrue(ScriptImplementations.isScriptImplementable(Fun.class));
		assertTrue(ScriptImplementations.acceptsScript(getProperty(B.class, "fun")));

		B java = (B) read(createDescriptorMap(B.class), "<B excluded-property='" + JAVA_FUN + "'/>");
		assertEquals(JavaFun.class, java.getExcludedProperty().getImplementationClass());

		Pattern error =
			Pattern.compile("Property 'excluded-property' accepts no script, only an implementation class or a static method(?!:)");
		assertIllegalXml("Script in attribute form.", "<B excluded-property='x -> 42'/>", error, B.class);
		assertIllegalXml("Script in element form.", "<B><excluded-property text='x -> 42'/></B>", error, B.class);
	}

	/**
	 * The JSON reader explains a script configured for a property that accepts none like the XML
	 * reader.
	 */
	public void testNoScriptImplementationJson() {
		assertIllegalJson("{\"java-only\": \"x -> 42\"}", "Property 'java-only' accepts no script");
		assertIllegalJson("{\"java-only\": {\"text\": \"x -> 42\"}}", "Property 'java-only' accepts no script");
		assertIllegalJson("{\"java-only-sub\": {\"text\": \"x -> 42\"}}",
			"it extends '" + JavaOnly.class.getName() + "'");
		assertIllegalJson("{\"excluded-property\": {\"text\": \"x -> 42\"}}",
			"Property 'excluded-property' accepts no script");
	}

	private void assertIllegalJson(String json, String expected) {
		ConfigurationDescriptor staticType = TypedConfiguration.getConfigurationDescriptor(B.class);
		try {
			new JsonConfigurationReader(context, staticType).setSource(CharacterContents.newContent(json)).read();
		} catch (Throwable ex) {
			StringBuilder messages = new StringBuilder();
			for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
				messages.append(cause.getMessage()).append('\n');
			}
			assertTrue(messages.toString(), messages.toString().contains(expected));
			return;
		}
		fail("Must not be readable: " + json);
	}

	public void testNoScriptImplementationKeepsClassNameError() {
		assertIllegalXml("A class name that does not resolve is reported as such.",
			"<B java-only='no.such.Clazz'/>", Pattern.compile("no\\.such\\.Clazz.*not found"), B.class);
	}

	public void testScriptAttribute() throws ConfigurationException {
		A a = read("<A fun='x -> 42' wildcard='y -> 13' known='z -> 7'/>");
		assertScript("x -> 42", a.getFun());
		assertScript("y -> 13", a.getWildcard());
		assertScript("z -> 7", a.getKnown());
		assertTrue("Script config must be an instance of the property type.",
			a.getKnown() instanceof StubScript.FunScript);
	}

	/**
	 * Method referenced in {@link #testMethodReferenceBesideScripts()}.
	 */
	public static Object echo(Object arg) {
		return "echo:" + arg;
	}

	/**
	 * A reference to a static method is neither a class name nor a script, and it is accepted by a
	 * property that accepts no script.
	 */
	public void testMethodReferenceBesideScripts() throws Exception {
		String reference = TestScriptImplementation.class.getName() + "#echo";
		A a = read("<A fun='" + reference + "' instance='" + reference + "'>"
			+ "<funs><fun method='" + reference + "'/><fun text='x -> 42'/></funs>"
			+ "</A>");
		assertTrue(ScriptImplementations.acceptsMethodReference(getProperty(A.class, A.FUN)));
		assertFalse("The script configuration is of a specific type.",
			ScriptImplementations.acceptsMethodReference(getProperty(A.class, "known")));
		assertTrue(a.getFun() instanceof MethodReference.Config<?>);
		assertEquals("echo:x", ((Fun) getInstance(a.getFun())).call("x"));
		assertEquals("echo:x", a.getInstance().call("x"));
		assertTrue(a.getFuns().get(0) instanceof MethodReference.Config<?>);
		assertScript("x -> 42", a.getFuns().get(1));

		String xml = toXML(a);
		assertTrue(xml, xml.contains("fun=\"" + reference + "\""));
		assertTrue(xml, xml.contains("<fun method=\"" + reference + "\""));
		assertEquals(a, fromXML(xml));

		B b = read(createDescriptorMap(B.class), "<B java-only='" + reference + "' excluded-property='" + reference
			+ "'><java-only-list><entry method='" + reference + "'/></java-only-list></B>");
		for (String name : new String[] { B.JAVA_ONLY, B.EXCLUDED_PROPERTY, B.JAVA_ONLY_LIST }) {
			PropertyDescriptor property = getProperty(B.class, name);
			assertFalse(name, ScriptImplementations.acceptsScript(property));
			assertTrue(name, ScriptImplementations.acceptsMethodReference(property));
		}
		assertEquals("echo:x", ((JavaOnly) getInstance(b.getJavaOnly())).call("x"));
		assertEquals("echo:x", ((Fun) getInstance(b.getExcludedProperty())).call("x"));
		assertEquals("echo:x", ((JavaOnly) getInstance(b.getJavaOnlyList().get(0))).call("x"));
	}

	public void testScriptVariableIsNoClassName() throws ConfigurationException {
		A a = read("<A fun='$x.name'/>");
		assertScript("$x.name", a.getFun());
	}

	public void testScriptElementText() throws ConfigurationException {
		A a = read("<A><fun>x -> 42</fun><known><![CDATA[x -> $x < 2]]></known></A>");
		assertScript("x -> 42", a.getFun());
		assertScript("x -> $x < 2", a.getKnown());
	}

	public void testClassNameElementText() throws ConfigurationException {
		A a = read("<A><fun>" + JAVA_FUN + "</fun></A>");
		assertJava(a.getFun());
	}

	public void testConcreteDefaultImplementationClass() throws ConfigurationException {
		A java = read("<A><with-default result='r1'/></A>");
		assertEquals("r1", assertJava(java.getWithDefault()).getResult());

		A script = read("<A with-default='x -> 42'/>");
		assertScript("x -> 42", script.getWithDefault());
	}

	public void testClassLessElement() throws ConfigurationException {
		A a = read("<A><fun text='x -> 42'/><two><text>both</text></two></A>");
		assertScript("x -> 42", a.getFun());
		assertScript("both", a.getTwo());
		TwoMethods two = getInstance(a.getTwo());
		assertEquals("both", two.first());
		assertEquals("both", two.second());
	}

	public void testInstantiateScript() throws ConfigurationException {
		A a = read("<A fun='x -> 42'/>");
		Fun fun = getInstance(a.getFun());
		assertTrue(Proxy.isProxyClass(fun.getClass()));
		assertEquals("x -> 42", fun.call("arg"));
		assertEquals("x -> 42", fun.callTwice("arg"));
	}

	public void testXmlRoundTrip() throws Exception {
		A a = read("<A fun='x -> 42' known='z -> 7'>"
			+ "<wildcard class='" + JAVA_FUN + "' result='r1'/>"
			+ "<two text='both'/>"
			+ "</A>");
		String xml = toXML(a);
		assertTrue(xml, xml.contains("fun=\"x -&gt; 42\"") || xml.contains("fun=\"x -> 42\""));
		assertTrue(xml, xml.contains("<wildcard class=\"" + JAVA_FUN + "\""));

		A copy = (A) fromXML(xml);
		assertEquals(a, copy);
		assertScript("x -> 42", copy.getFun());
		assertScript("z -> 7", copy.getKnown());
		assertJava(copy.getWildcard());
		assertScript("both", copy.getTwo());
	}

	public void testXmlClassLessElement() throws Exception {
		A a = read("<A><two text='both'/></A>");
		String xml = toXML(a);
		assertTrue(xml, xml.contains("<two "));
		assertFalse("Implementation class implied by the property: " + xml, xml.contains("class="));
		assertFalse("Configuration interface implied by the property: " + xml, xml.contains("interface=\""
			+ StubScript.Config.class.getName()));

		A copy = (A) fromXML(xml);
		assertEquals(a, copy);
		assertScript("both", copy.getTwo());
	}

	public void testXmlExplicitClassStaysExplicit() throws Exception {
		A a = read("<A><two class='" + StubScript.class.getName() + "' text='both'/></A>");
		String xml = toXML(a);
		assertTrue("Without the interface preset by the provider, the element is not implied: " + xml,
			xml.contains("class="));
		assertEquals(a, fromXML(xml));
	}

	public void testJsonClassLessObject() throws Exception {
		ConfigurationDescriptor staticType = TypedConfiguration.getConfigurationDescriptor(A.class);
		A a = (A) new JsonConfigurationReader(context, staticType)
			.setSource(CharacterContents.newContent("{\"two\": {\"text\": \"both\"}}"))
			.read();
		assertScript("both", a.getTwo());
		assertEquals("both", ((TwoMethods) getInstance(a.getTwo())).second());

		StringWriter buffer = new StringWriter();
		new JsonConfigurationWriter(buffer).write(staticType, a);
		String json = buffer.toString();
		assertFalse("Type implied by the property: " + json, json.contains(StubScript.class.getName()));

		A copy = (A) new JsonConfigurationReader(context, staticType)
			.setSource(CharacterContents.newContent(json))
			.read();
		assertEquals(a, copy);
		assertScript("both", copy.getTwo());
	}

	public void testXmlRoundTripSpecialCharacters() throws Exception {
		A a = read("<A><fun><![CDATA[x -> $x < 2]]></fun></A>");
		String xml = toXML(a);
		A copy = (A) fromXML(xml);
		assertEquals(a, copy);
		assertScript("x -> $x < 2", copy.getFun());
	}

	public void testJsonRoundTrip() throws Exception {
		A a = read("<A fun='x -> 42' known='z -> 7'>"
			+ "<wildcard class='" + JAVA_FUN + "' result='r1'/>"
			+ "</A>");
		ConfigurationDescriptor staticType = TypedConfiguration.getConfigurationDescriptor(A.class);
		StringWriter buffer = new StringWriter();
		new JsonConfigurationWriter(buffer).write(staticType, a);
		String json = buffer.toString();
		assertTrue(json, json.contains("\"x -> 42\""));

		A copy = (A) new JsonConfigurationReader(context, staticType)
			.setSource(CharacterContents.newContent(json))
			.read();
		assertEquals(a, copy);
		assertScript("x -> 42", copy.getFun());
		assertScript("z -> 7", copy.getKnown());
		assertJava(copy.getWildcard());
	}

	public void testJsonClassName() throws Exception {
		ConfigurationDescriptor staticType = TypedConfiguration.getConfigurationDescriptor(A.class);
		A a = (A) new JsonConfigurationReader(context, staticType)
			.setSource(CharacterContents.newContent("{\"fun\": \"" + JAVA_FUN + "\"}"))
			.read();
		assertJava(a.getFun());
	}

	public void testUnresolvableClassName() {
		assertIllegalXml("Class name that does not resolve.", "<A fun='no.such.Clazz'/>",
			Pattern.compile("no\\.such\\.Clazz"), A.class);
	}

	public void testUnsupportedSubInterface() {
		assertIllegalXml("Property type not supported by the provider.", "<A other='x -> 42'/>",
			Pattern.compile("x -> 42"), A.class);
	}

	public void testNoTextFormForMultipleMethods() {
		assertIllegalXml("No text form for interfaces with more than one method.", "<A two='x -> 42'/>",
			Pattern.compile("x -> 42"), A.class);
		assertIllegalXml("No text form for interfaces with more than one method.", "<A><two>x -> 42</two></A>",
			Pattern.compile("no format"), A.class);
	}

	public void testWithoutProvider() {
		ScriptImplementationProvider stub = ScriptImplementations.installProvider(null);
		try {
			assertNull(ScriptImplementations.getProvider());
			PropertyDescriptor property = getProperty(WithoutProvider.class, "fun");
			assertFalse(ScriptImplementations.acceptsScript(property));
			assertTrue("A static method needs no provider.", ScriptImplementations.acceptsMethodReference(property));
			assertIllegalXml("Script text without provider.", "<WithoutProvider fun='x -> 42'/>",
				Pattern.compile("x -> 42"), WithoutProvider.class);
		} finally {
			ScriptImplementations.installProvider(stub);
		}
	}

	public void testAcceptsScriptInCollectionsAndInstances() {
		assertTrue(ScriptImplementations.acceptsScript(getProperty(A.class, "funs")));
		assertTrue(ScriptImplementations.acceptsScript(getProperty(A.class, A.INSTANCE)));
		assertTrue(ScriptImplementations.acceptsScript(getProperty(A.class, "instances")));
		assertFalse("Instance type is a class.",
			ScriptImplementations.acceptsScript(getProperty(A.class, "java-instance")));

		assertNull("No text form for list entries.", getProperty(A.class, "funs").getValueProvider());
		assertNotNull("Instance of a functional interface has a text form.",
			getProperty(A.class, A.INSTANCE).getValueProvider());
	}

	/**
	 * A list property with a format of its own keeps the format for its value and accepts scripts
	 * as entries. A single-valued property with a format of its own accepts no script.
	 */
	public void testFormattedList() throws Exception {
		PropertyDescriptor formattedFuns = getProperty(A.class, "formatted-funs");
		assertTrue(ScriptImplementations.acceptsScript(formattedFuns));
		assertSame(ResultsFormat.INSTANCE, formattedFuns.getValueProvider());

		List<PolymorphicConfiguration<? extends Fun>> shortForm =
			((A) read("<A formatted-funs='r1, r2'/>")).getFormattedFuns();
		assertEquals(2, shortForm.size());
		assertEquals("r1", getInstance(shortForm.get(0)).call(null));
		assertEquals("r2", getInstance(shortForm.get(1)).call(null));

		List<PolymorphicConfiguration<? extends Fun>> entries = ((A) read("<A><formatted-funs>"
			+ "<fun class='" + JAVA_FUN + "' result='r1'/>"
			+ "<fun text='x -> 1'/>"
			+ "</formatted-funs></A>")).getFormattedFuns();
		assertEquals(2, entries.size());
		assertEquals("r1", assertJava(entries.get(0)).getResult());
		assertScript("x -> 1", entries.get(1));
		assertEquals("x -> 1", getInstance(entries.get(1)).call(null));

		PropertyDescriptor formattedFun = getProperty(A.class, "formatted-fun");
		assertFalse(ScriptImplementations.acceptsScript(formattedFun));
		assertSame(ResultFormat.INSTANCE, formattedFun.getValueProvider());
		assertEquals("x -> 1", getInstance(((A) read("<A formatted-fun='x -> 1'/>")).getFormattedFun()).call(null));
	}

	public void testListEntries() throws Exception {
		A a = read("<A><funs>"
			+ "<fun class='" + JAVA_FUN + "' result='r1'/>"
			+ "<fun text='x -> 1'/>"
			+ "<fun><text>x -> 2</text></fun>"
			+ "</funs></A>");
		List<PolymorphicConfiguration<? extends Fun>> funs = a.getFuns();
		assertEquals(3, funs.size());
		assertEquals("r1", assertJava(funs.get(0)).getResult());
		assertScript("x -> 1", funs.get(1));
		assertScript("x -> 2", funs.get(2));
		assertEquals("r1", getInstance(funs.get(0)).call(null));
		assertEquals("x -> 1", getInstance(funs.get(1)).call(null));

		String xml = toXML(a);
		assertTrue(xml, xml.contains("<fun class=\"" + JAVA_FUN + "\""));
		assertEquals("Script entries are written without implementation class: " + xml, 1,
			xml.split("class=", -1).length - 1);
		A copy = (A) fromXML(xml);
		assertEquals(a, copy);

		ConfigurationDescriptor staticType = TypedConfiguration.getConfigurationDescriptor(A.class);
		StringWriter buffer = new StringWriter();
		new JsonConfigurationWriter(buffer).write(staticType, a);
		String json = buffer.toString();
		assertFalse("Type implied by the property: " + json, json.contains(StubScript.class.getName()));
		A jsonCopy = (A) new JsonConfigurationReader(context, staticType)
			.setSource(CharacterContents.newContent(json))
			.read();
		assertEquals(a, jsonCopy);
	}

	public void testNoTextFormForListEntries() {
		assertIllegalXml("List entries are no scripts in text form.", "<A funs='x -> 1'/>",
			Pattern.compile("x -> 1"), A.class);
	}

	public void testInstanceFormat() throws Exception {
		Fun attribute = ((A) read("<A instance='x -> 42'/>")).getInstance();
		assertTrue(Proxy.isProxyClass(attribute.getClass()));
		assertEquals("x -> 42", attribute.call(null));
		assertScript("x -> 42", (PolymorphicConfiguration<?>) ((ConfiguredInstance<?>) attribute).getConfig());

		assertEquals("x -> 1", ((A) read("<A><instance>x -> 1</instance></A>")).getInstance().call(null));
		assertEquals("x -> 2", ((A) read("<A><instance text='x -> 2'/></A>")).getInstance().call(null));

		Fun java = ((A) read("<A instance='" + JAVA_FUN + "'/>")).getInstance();
		assertTrue(java instanceof JavaFun);

		A a = read("<A instance='x -> 42'/>");
		String xml = toXML(a);
		assertTrue(xml, xml.contains("instance=\"x -&gt; 42\"") || xml.contains("instance=\"x -> 42\""));
		assertEquals("x -> 42", ((A) fromXML(xml)).getInstance().call(null));

		ConfigurationDescriptor staticType = TypedConfiguration.getConfigurationDescriptor(A.class);
		StringWriter buffer = new StringWriter();
		new JsonConfigurationWriter(buffer).write(staticType, a);
		String json = buffer.toString();
		assertTrue(json, json.contains("\"x -> 42\""));
		A jsonCopy = (A) new JsonConfigurationReader(context, staticType)
			.setSource(CharacterContents.newContent(json))
			.read();
		assertEquals("x -> 42", jsonCopy.getInstance().call(null));
	}

	/**
	 * The text of an instance that has no script configuration is the name of its class, and only
	 * a script is written in text form.
	 */
	public void testInstanceWithoutScript() throws Exception {
		PropertyDescriptor property = getProperty(A.class, A.INSTANCE);
		@SuppressWarnings("unchecked")
		ConfigurationValueProvider<Object> format = property.getValueProvider();
		assertNotNull("Functional interface has a text form.", format);

		A a = TypedConfiguration.newConfigItem(A.class);
		Fun plain = new PlainFun();
		a.setInstance(plain);
		assertSame(plain, a.getInstance());
		assertFalse("An instance without configuration is no script.", format.isLegalValue(plain));
		assertEquals(PlainFun.class.getName(), format.getSpecification(plain));

		Fun java = ((A) read("<A instance='" + JAVA_FUN + "'/>")).getInstance();
		assertFalse("A configured Java implementation is no script.", format.isLegalValue(java));
		assertEquals(JAVA_FUN, format.getSpecification(java));

		Fun script = ((A) read("<A instance='x -> 42'/>")).getInstance();
		assertTrue(format.isLegalValue(script));
		assertEquals("x -> 42", format.getSpecification(script));

		assertEquals("", format.getSpecification(null));
	}

	/**
	 * The text of the configuration of a Java implementation is the name of its implementation
	 * class.
	 */
	public void testJavaConfigurationSpecification() throws Exception {
		PropertyDescriptor property = getProperty(A.class, A.FUN);
		@SuppressWarnings("unchecked")
		ConfigurationValueProvider<Object> format = property.getValueProvider();

		PolymorphicConfiguration<?> java = ((A) read("<A fun='" + JAVA_FUN + "'/>")).getFun();
		assertFalse(format.isLegalValue(java));
		assertEquals(JAVA_FUN, format.getSpecification(java));
		assertJava((PolymorphicConfiguration<?>) format.getValue(A.FUN, format.getSpecification(java)));

		PolymorphicConfiguration<?> script = ((A) read("<A fun='x -> 42'/>")).getFun();
		assertTrue(format.isLegalValue(script));
		assertEquals("x -> 42", format.getSpecification(script));
	}

	public void testInstanceList() throws Exception {
		A a = read("<A><instances>"
			+ "<fun text='x -> 3'/>"
			+ "<fun class='" + JAVA_FUN + "' result='r'/>"
			+ "</instances></A>");
		List<Fun> instances = a.getInstances();
		assertEquals(2, instances.size());
		assertEquals("x -> 3", instances.get(0).call(null));
		assertEquals("r", instances.get(1).call(null));

		String xml = toXML(a);
		List<Fun> copy = ((A) fromXML(xml)).getInstances();
		assertEquals(xml, "x -> 3", copy.get(0).call(null));
		assertEquals(xml, "r", copy.get(1).call(null));
	}

	public void testNoScriptForClassInstance() {
		assertIllegalXml("Instance type is no interface.", "<A java-instance='x -> 1'/>",
			Pattern.compile("x -> 1"), A.class);
	}

	public void testIsClassName() {
		assertTrue(ScriptImplementations.isClassName("a.b.C"));
		assertTrue(ScriptImplementations.isClassName("a.b.C$D"));
		assertTrue(ScriptImplementations.isClassName(" a.b.C "));
		assertFalse(ScriptImplementations.isClassName("C"));
		assertFalse(ScriptImplementations.isClassName("a..C"));
		assertFalse(ScriptImplementations.isClassName("a.b."));
		assertFalse(ScriptImplementations.isClassName("$x.name"));
		assertFalse(ScriptImplementations.isClassName("x -> x.y"));
		assertFalse(ScriptImplementations.isClassName("a.b()"));
		assertFalse(ScriptImplementations.isClassName(""));
	}

	public void testServiceLoaderLookup() throws IOException {
		assertSame(StubProvider.class, lookup(StubProvider.class.getName()).getClass());
		assertNull(lookup());
		try {
			lookup(StubProvider.class.getName(), OtherStubProvider.class.getName());
			fail("At most one provider must be registered.");
		} catch (IllegalStateException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(OtherStubProvider.class.getName()));
		}
	}

	private ScriptImplementationProvider lookup(String... providerClasses) throws IOException {
		File dir = Files.createTempDirectory(TestScriptImplementation.class.getSimpleName()).toFile();
		try {
			if (providerClasses.length > 0) {
				File serviceFile = new File(dir, SERVICE_FILE);
				serviceFile.getParentFile().mkdirs();
				Files.write(serviceFile.toPath(), List.of(providerClasses), StandardCharsets.UTF_8);
			}
			ClassLoader parent = new ClassLoader(null) {
				// Hides the service registrations of the test class path.
				@Override
				protected Class<?> findClass(String name) throws ClassNotFoundException {
					return TestScriptImplementation.class.getClassLoader().loadClass(name);
				}
			};
			try (URLClassLoader loader = new URLClassLoader(new URL[] { dir.toURI().toURL() }, parent)) {
				return ScriptImplementations.lookup(loader);
			}
		} finally {
			deleteRecursively(dir);
		}
	}

	private static void deleteRecursively(File file) {
		File[] children = file.listFiles();
		if (children != null) {
			for (File child : children) {
				deleteRecursively(child);
			}
		}
		file.delete();
	}

	public void testFactoryMethodReturningInterface() throws ConfigurationException {
		StubScript.Config<?> config = TypedConfiguration.newConfigItem(StubScript.Config.class);
		config.setText("t");
		config.setInterface(Fun.class);
		Object instance = getInstance(config);
		assertTrue(instance instanceof Fun);
		assertEquals("script(t)", instance.toString());
	}

	public void testResolveType() throws Exception {
		Type context = A.class.getMethod("getKnown").getGenericReturnType();
		Type implementationType = JavaTypeUtil.resolve(context, PolymorphicConfiguration.class.getTypeParameters()[0]);
		assertEquals(Fun.class, implementationType);

		@SuppressWarnings("unused")
		class Holder {
			UnaryOperator<List<String>> _op;
		}
		Type operatorType = Holder.class.getDeclaredField("_op").getGenericType();
		Type resultType =
			JavaTypeUtil.resolve(operatorType, Function.class.getMethod("apply", Object.class).getGenericReturnType());
		assertEquals("java.util.List<java.lang.String>", resultType.getTypeName());
	}

	public void testAbstractMethods() {
		assertEquals(1, JavaTypeUtil.getAbstractMethods(Fun.class).size());
		assertEquals(2, JavaTypeUtil.getAbstractMethods(TwoMethods.class).size());
		assertEquals(1, JavaTypeUtil.getAbstractMethods(UnaryOperator.class).size());
		assertEquals(1, JavaTypeUtil.getAbstractMethods(Comparable.class).size());
		assertEquals(1, JavaTypeUtil.getAbstractMethods(Runnable.class).size());
	}

	private static JavaFun.Config<?> assertJava(PolymorphicConfiguration<?> config) {
		assertNotNull(config);
		assertEquals(JavaFun.class, config.getImplementationClass());
		assertTrue(config instanceof JavaFun.Config<?>);
		return (JavaFun.Config<?>) config;
	}

	private static void assertScript(String expectedText, PolymorphicConfiguration<?> config) {
		assertTrue("Not a script: " + config, config instanceof StubScript.Config<?>);
		assertEquals(expectedText, ((StubScript.Config<?>) config).getText());
	}

	public static Test suite() {
		return BasicTestSetup.createBasicTestSetup(new TestSuite(TestScriptImplementation.class));
	}

}
