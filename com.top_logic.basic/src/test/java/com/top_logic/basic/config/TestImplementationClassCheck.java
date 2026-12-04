/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.config.AbstractTypedConfigurationTestCase;
import test.com.top_logic.basic.config.script.TestScriptImplementation;
import test.com.top_logic.basic.config.script.TestScriptImplementation.StubProvider;

import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.json.JsonConfigurationReader;
import com.top_logic.basic.config.script.ScriptImplementationProvider;
import com.top_logic.basic.config.script.ScriptImplementations;
import com.top_logic.basic.io.character.CharacterContents;

/**
 * Test that reading a configuration rejects an implementation class that does not create instances
 * of the {@link PropertyDescriptor#getInstanceType() instance type} of the property it is
 * configured for.
 */
@SuppressWarnings("javadoc")
public class TestImplementationClassCheck extends AbstractTypedConfigurationTestCase {

	private static final String FUN_IMPL = FunImpl.class.getName();

	private static final String SUB_FUN_IMPL = SubFunImpl.class.getName();

	private static final String NOT_FUN = NotFun.class.getName();

	private static final Pattern NOT_A_SUBTYPE = Pattern.compile(
		"ERROR_IMPLEMENTATION_CLASS_INCOMPATIBLE__CLASS_TYPE_PROPERTY|is not a subtype of");

	/**
	 * Type of the instances expected by the properties of {@link Holder}.
	 */
	public interface Fun {
		Object call();
	}

	/**
	 * Implementation of {@link Fun}.
	 */
	public static class FunImpl extends AbstractConfiguredInstance<FunImpl.Config<?>> implements Fun {

		public interface Config<I extends FunImpl> extends PolymorphicConfiguration<I> {
			String getResult();
		}

		public FunImpl(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		public Object call() {
			return getConfig().getResult();
		}
	}

	/**
	 * Subclass of {@link FunImpl}.
	 */
	public static class SubFunImpl extends FunImpl {

		public SubFunImpl(InstantiationContext context, Config<?> config) {
			super(context, config);
		}
	}

	/**
	 * Configured class that does not implement {@link Fun}.
	 */
	public static class NotFun extends AbstractConfiguredInstance<NotFun.Config<?>> {

		public interface Config<I extends NotFun> extends PolymorphicConfiguration<I> {
			String getResult();
		}

		public NotFun(InstantiationContext context, Config<?> config) {
			super(context, config);
		}
	}

	/**
	 * Class that does not implement {@link Fun} but creates {@link Fun} instances in its factory
	 * method.
	 */
	public static final class FunFactory {

		private FunFactory() {
			// Factory only.
		}

		public static Object newInstance(InstantiationContext context, PolymorphicConfiguration<?> config) {
			return Proxy.newProxyInstance(Fun.class.getClassLoader(), new Class<?>[] { Fun.class },
				(proxy, method, args) -> "proxy");
		}
	}

	/**
	 * Class whose factory method creates instances of a class that does not implement
	 * {@link Fun}.
	 */
	public static final class NotFunFactory {

		private NotFunFactory() {
			// Factory only.
		}

		public static NotFunFactory newInstance(InstantiationContext context, PolymorphicConfiguration<?> config) {
			return new NotFunFactory();
		}
	}

	/**
	 * Class that does not implement {@link Fun} but provides a {@link Fun} singleton.
	 */
	public static final class FunSingletonHolder {

		public static final Fun INSTANCE = () -> "singleton";

		private FunSingletonHolder() {
			// Holder only.
		}
	}

	/**
	 * Class that does not implement {@link Fun} but provides a {@link Fun} through a singleton
	 * lookup method.
	 */
	public static final class FunLookupHolder {

		private static final Fun FUN = () -> "lookup";

		private FunLookupHolder() {
			// Holder only.
		}

		public static Fun getInstance() {
			return FUN;
		}
	}

	/**
	 * Class whose singleton is not a {@link Fun}.
	 */
	public static final class NotFunSingletonHolder {

		public static final String INSTANCE = "not a fun";

		private NotFunSingletonHolder() {
			// Holder only.
		}
	}

	/**
	 * Class whose singleton lookup method does not return a {@link Fun}.
	 */
	public static final class NotFunLookupHolder {

		private NotFunLookupHolder() {
			// Holder only.
		}

		public static String getInstance() {
			return "not a fun";
		}
	}

	public interface Holder extends ConfigurationItem {

		String FUN = "fun";

		String TYPED = "typed";

		String ANY = "any";

		String FUNS = "funs";

		String FUN_MAP = "fun-map";

		@Name(FUN)
		PolymorphicConfiguration<? extends Fun> getFun();

		@Name(TYPED)
		FunImpl.Config<?> getTyped();

		@Name(ANY)
		PolymorphicConfiguration<?> getAny();

		@Name(FUNS)
		@EntryTag("fun")
		List<PolymorphicConfiguration<? extends Fun>> getFuns();

		@Name(FUN_MAP)
		@EntryTag("fun")
		@Key(PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME)
		Map<Class<?>, PolymorphicConfiguration<? extends Fun>> getFunMap();
	}

	@Override
	protected Map<String, ConfigurationDescriptor> getDescriptors() {
		return createDescriptorMap(Holder.class);
	}

	public void testElementForm() throws ConfigurationException {
		Holder holder = read("<Holder><fun class='" + FUN_IMPL + "' result='r1'/></Holder>");
		assertEquals("r1", getInstance(holder.getFun()).call());
	}

	public void testElementFormSubclass() throws ConfigurationException {
		Holder holder = read("<Holder><fun class='" + SUB_FUN_IMPL + "' result='r1'/>"
			+ "<typed class='" + SUB_FUN_IMPL + "'/></Holder>");
		assertEquals(SubFunImpl.class, holder.getFun().getImplementationClass());
		assertEquals(SubFunImpl.class, holder.getTyped().getImplementationClass());
	}

	public void testElementFormFactoryMethod() throws ConfigurationException {
		Holder holder = read("<Holder><fun class='" + FunFactory.class.getName() + "'/></Holder>");
		assertEquals("proxy", getInstance(holder.getFun()).call());
	}

	public void testSingletonField() throws ConfigurationException {
		Holder holder = read("<Holder fun='" + FunSingletonHolder.class.getName() + "'>"
			+ "<funs><fun class='" + FunSingletonHolder.class.getName() + "'/></funs></Holder>");
		assertSame(FunSingletonHolder.INSTANCE, getInstance(holder.getFun()));
		assertSame(FunSingletonHolder.INSTANCE, getInstance(holder.getFuns().get(0)));
	}

	public void testSingletonLookup() throws ConfigurationException {
		Holder holder = read("<Holder><fun class='" + FunLookupHolder.class.getName() + "'/></Holder>");
		assertSame(FunLookupHolder.getInstance(), getInstance(holder.getFun()));
	}

	public void testIncompatibleSingletonField() {
		assertIllegalXml("Singleton of incompatible type must be rejected.",
			"<Holder fun='" + NotFunSingletonHolder.class.getName() + "'/>", NOT_A_SUBTYPE, Holder.class);
		assertIllegalXml("Singleton of incompatible type must be rejected.",
			"<Holder><fun class='" + NotFunSingletonHolder.class.getName() + "'/></Holder>", NOT_A_SUBTYPE,
			Holder.class);
	}

	public void testIncompatibleSingletonLookup() {
		assertIllegalXml("Singleton of incompatible type must be rejected.",
			"<Holder><fun class='" + NotFunLookupHolder.class.getName() + "'/></Holder>", NOT_A_SUBTYPE,
			Holder.class);
	}

	public void testUntypedProperty() throws ConfigurationException {
		Holder holder = read("<Holder any='" + NOT_FUN + "'/>");
		assertEquals(NotFun.class, holder.getAny().getImplementationClass());
	}

	public void testAttributeForm() throws ConfigurationException {
		Holder holder = read("<Holder fun='" + FUN_IMPL + "'/>");
		assertEquals(FunImpl.class, holder.getFun().getImplementationClass());
	}

	public void testListAndMap() throws ConfigurationException {
		Holder holder = read("<Holder>"
			+ "<funs><fun class='" + FUN_IMPL + "'/><fun class='" + SUB_FUN_IMPL + "'/></funs>"
			+ "<fun-map><fun class='" + FUN_IMPL + "'/></fun-map>"
			+ "</Holder>");
		assertEquals(2, holder.getFuns().size());
		assertEquals(1, holder.getFunMap().size());
	}

	public void testIncompatibleElementForm() {
		assertIncompatible("<Holder><fun class='" + NOT_FUN + "'/></Holder>", Fun.class, "getFun");
	}

	public void testIncompatibleTypedProperty() {
		assertIncompatible("<Holder><typed class='" + NOT_FUN + "'/></Holder>", FunImpl.class, "getTyped");
	}

	public void testIncompatibleAttributeForm() {
		assertIncompatible("<Holder fun='" + NOT_FUN + "'/>", Fun.class, "getFun");
	}

	public void testIncompatibleFactoryMethod() {
		assertIncompatible("<Holder><fun class='" + NotFunFactory.class.getName() + "'/></Holder>",
			Fun.class, "getFun");
	}

	public void testIncompatibleListElement() {
		assertIncompatible(
			"<Holder><funs><fun class='" + FUN_IMPL + "'/><fun class='" + NOT_FUN + "'/></funs></Holder>",
			Fun.class, "getFuns");
	}

	public void testIncompatibleMapElement() {
		assertIncompatible("<Holder><fun-map><fun class='" + NOT_FUN + "'/></fun-map></Holder>",
			Fun.class, "getFunMap");
	}

	public void testJson() throws ConfigurationException {
		Holder holder = readJson("{\"fun\": [\"" + FUN_IMPL + "\", {\"result\": \"r1\"}],"
			+ " \"funs\": [[\"" + SUB_FUN_IMPL + "\", {}]]}");
		assertEquals("r1", getInstance(holder.getFun()).call());
		assertEquals(SubFunImpl.class, holder.getFuns().get(0).getImplementationClass());
	}

	public void testIncompatibleJson() {
		assertIncompatibleJson("{\"fun\": [\"" + NOT_FUN + "\", {}]}");
		assertIncompatibleJson("{\"funs\": [[\"" + NOT_FUN + "\", {}]]}");
	}

	public void testScriptImplementationFormat() throws ConfigurationException {
		ScriptImplementationProvider before = ScriptImplementations.installProvider(new StubProvider());
		try {
			PropertyDescriptor property = getProperty(TestScriptImplementation.A.class, TestScriptImplementation.A.FUN);
			ConfigurationValueProvider<?> format = property.getValueProvider();
			assertNotNull(format);

			String funImpl = TestScriptImplementation.JavaFun.class.getName();
			assertEquals(TestScriptImplementation.JavaFun.class,
				((PolymorphicConfiguration<?>) format.getValue(TestScriptImplementation.A.FUN, funImpl))
					.getImplementationClass());

			try {
				format.getValue(TestScriptImplementation.A.FUN, NOT_FUN);
				fail("Class not implementing the property type must be rejected.");
			} catch (ConfigurationException ex) {
				BasicTestCase.assertErrorMessage("Incompatible class.", NOT_A_SUBTYPE, ex);
				BasicTestCase.assertErrorMessage("Expected type named.",
					Pattern.compile(Pattern.quote(TestScriptImplementation.Fun.class.getName())), ex);
			}
		} finally {
			ScriptImplementations.installProvider(before);
		}
	}

	private void assertIncompatible(String xml, Class<?> expectedType, String getterName) {
		assertIllegalXml("Class not implementing the property type must be rejected.", xml, NOT_A_SUBTYPE,
			Holder.class);
		assertIllegalXml("Error names the class.", xml, Pattern.compile(Pattern.quote(NOT_FUN) + "|"
			+ Pattern.quote(NotFunFactory.class.getName())), Holder.class);
		assertIllegalXml("Error names the expected type.", xml,
			Pattern.compile(Pattern.quote("subtype of \"" + expectedType.getName() + "\"")), Holder.class);
		String property = Holder.class.getName() + "." + getterName + "()";
		assertIllegalXml("Error names the property.", xml,
			Pattern.compile(Pattern.quote("required by the property \"" + property + "\"")), Holder.class);
	}

	private void assertIncompatibleJson(String json) {
		try {
			readJson(json);
			fail("Class not implementing the property type must be rejected: " + json);
		} catch (ConfigurationException ex) {
			BasicTestCase.assertErrorMessage(json, NOT_A_SUBTYPE, ex);
		} catch (RuntimeException ex) {
			BasicTestCase.assertErrorMessage(json, NOT_A_SUBTYPE, ex);
		}
	}

	private Holder readJson(String json) throws ConfigurationException {
		ConfigurationDescriptor staticType = TypedConfiguration.getConfigurationDescriptor(Holder.class);
		return (Holder) new JsonConfigurationReader(context, staticType)
			.setSource(CharacterContents.newContent(json))
			.read();
	}

	public static Test suite() {
		return suite(TestImplementationClassCheck.class);
	}

}
