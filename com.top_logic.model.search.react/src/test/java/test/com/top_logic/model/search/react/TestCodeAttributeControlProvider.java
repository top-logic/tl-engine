/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.react;

import java.util.HashSet;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.element.meta.form.fieldprovider.format.ConfigurationFormatProvider;
import com.top_logic.element.meta.form.fieldprovider.format.JSONFormatProvider;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.codeedit.CodeEditorLanguage;
import com.top_logic.layout.react.codeedit.ReactCodeEditorControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactTextInputControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.AnnotationLookup;
import com.top_logic.model.annotate.TLAnnotation;
import com.top_logic.model.search.persistency.attribute.tempate.TemplateStorageMapping;
import com.top_logic.model.search.react.CodeAttributeControlProvider;
import com.top_logic.model.util.TLModelUtil;

/**
 * Tests that the React forms edit attributes of the types
 * {@link CodeAttributeControlProvider#CODE_TYPE} and {@link CodeAttributeControlProvider#JSON_TYPE}
 * in the code editor, in the language of their
 * {@link com.top_logic.model.search.annotate.CodeEditorLanguage code editor language annotation}.
 */
public class TestCodeAttributeControlProvider extends AbstractSearchExpressionTest {

	private static final String CMD_VALUE_CHANGED = ReactFormFieldControl.CMD_VALUE_CHANGED;

	/** The argument and state key of the edited text. */
	private static final String VALUE = "value";

	/** The property of the code editor language annotation naming the language. */
	private static final String ANNOTATION_VALUE = "value";

	private static final String ITEM = "TestScriptActions:Item";

	private ReactContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	@Override
	protected void tearDown() throws Exception {
		_context = null;
		super.tearDown();
	}

	/**
	 * A code attribute annotated with a language is edited in the code editor in that language.
	 */
	public void testAnnotatedCode() {
		ReactControl control = control("htmlCode", new AbstractFieldModel("<p/>"));
		assertCodeEditor(control, CodeEditorLanguage.HTML);
		assertEquals("<p/>", control.scriptingScalarState().get(VALUE));
	}

	/**
	 * A code attribute without annotation is edited as plain text in the code editor.
	 */
	public void testCodeWithoutAnnotation() {
		assertCodeEditor(control("plainCode", new AbstractFieldModel(null)), CodeEditorLanguage.PLAIN);
	}

	/**
	 * A code attribute naming a language the editor does not know is edited in the language of its
	 * type, as if it named none.
	 */
	public void testCodeWithUnknownLanguage() {
		assertCodeEditor(control("unknownCode", new AbstractFieldModel(null)), CodeEditorLanguage.PLAIN);
	}

	/**
	 * A control annotated at the attribute wins over the code editor of its type.
	 */
	public void testInputControlWins() {
		ReactControl control = control("textCode", new AbstractFieldModel(null));
		assertTrue("Got " + control.getClass().getName(), control instanceof ReactTextInputControl);
	}

	/**
	 * A JSON attribute without annotation is edited as JSON, a JSON attribute with annotation in the
	 * annotated language.
	 */
	public void testJsonLanguage() {
		assertCodeEditor(control("json", new AbstractFieldModel(null)), CodeEditorLanguage.JSON);
		assertCodeEditor(control("markdownJson", new AbstractFieldModel(null)), CodeEditorLanguage.MARKDOWN);
	}

	/**
	 * The editor of a JSON attribute shows the text of the stored structure, and an entered text is
	 * stored as the structure it describes.
	 */
	public void testJsonRoundTrip() {
		AbstractFieldModel model = new AbstractFieldModel(Map.of("a", 1L));
		ReactControl control = control("json", model);

		Object shown = control.scriptingScalarState().get(VALUE);
		assertTrue("Got " + shown, shown instanceof String);
		assertTrue("Got " + shown, ((String) shown).contains("\"a\""));

		control.executeCommand(CMD_VALUE_CHANGED, Map.of(VALUE, "[1, \"x\", {\"b\": true}]"));

		assertFalse(model.hasError());
		Object stored = model.getValue();
		assertTrue("Got " + stored, stored instanceof List);
		List<?> list = (List<?>) stored;
		assertEquals(3, list.size());
		assertEquals("x", list.get(1));
		assertEquals(Map.of("b", Boolean.TRUE), list.get(2));
		assertEquals("The editor keeps the text as it was typed", "[1, \"x\", {\"b\": true}]",
			control.scriptingScalarState().get(VALUE));

		control.executeCommand(CMD_VALUE_CHANGED, Map.of(VALUE, "  "));
		assertFalse(model.hasError());
		assertNull("An empty text clears the value", model.getValue());
	}

	/**
	 * A text that is no JSON is reported on the field and leaves the stored structure untouched,
	 * until a readable text or another value replaces it.
	 */
	public void testInvalidJson() {
		Map<String, Object> original = Map.of("a", 1L);
		AbstractFieldModel model = new AbstractFieldModel(original);
		ReactControl control = control("json", model);

		control.executeCommand(CMD_VALUE_CHANGED, Map.of(VALUE, "{\"a\": "));
		assertTrue("The input error keeps a form from saving", model.hasError());
		assertSame(original, model.getValue());

		control.executeCommand(CMD_VALUE_CHANGED, Map.of(VALUE, "{\"a\": 2} x"));
		assertTrue("Text after the structure is not readable", model.hasError());
		assertSame(original, model.getValue());
		ReactControl rebuilt = control("json", model);
		assertEquals("An editor created anew shows the text to correct.", "{\"a\": 2} x",
			rebuilt.scriptingScalarState().get(VALUE));

		control.executeCommand(CMD_VALUE_CHANGED, Map.of(VALUE, "{\"a\": 2}"));
		assertFalse("A corrected text clears the error", model.hasError());
		Object corrected = model.getValue();
		assertTrue("Got " + corrected, corrected instanceof Map);
		assertEquals(2L, ((Number) ((Map<?, ?>) corrected).get("a")).longValue());

		control.executeCommand(CMD_VALUE_CHANGED, Map.of(VALUE, "["));
		assertTrue(model.hasError());
		assertEquals("[", rebuilt.scriptingScalarState().get(VALUE));
		model.setValue(List.of());
		assertFalse("A new value clears the error", model.hasError());
		assertEquals("[]", rebuilt.scriptingScalarState().get(VALUE));
	}

	/**
	 * Each language the annotation offers selects the editor language of the same name.
	 */
	public void testAllLanguageModes() {
		CodeAttributeControlProvider provider = provider(CodeEditorLanguage.JSON);
		Map<String, CodeEditorLanguage> expected = Map.of(
			com.top_logic.model.search.annotate.CodeEditorLanguage.MODE_TEXT, CodeEditorLanguage.PLAIN,
			com.top_logic.model.search.annotate.CodeEditorLanguage.MODE_CSS, CodeEditorLanguage.CSS,
			com.top_logic.model.search.annotate.CodeEditorLanguage.MODE_HTML, CodeEditorLanguage.HTML,
			com.top_logic.model.search.annotate.CodeEditorLanguage.MODE_XML, CodeEditorLanguage.XML,
			com.top_logic.model.search.annotate.CodeEditorLanguage.MODE_JAVASCRIPT, CodeEditorLanguage.JAVASCRIPT,
			com.top_logic.model.search.annotate.CodeEditorLanguage.MODE_JSON, CodeEditorLanguage.JSON,
			com.top_logic.model.search.annotate.CodeEditorLanguage.MODE_MARKDOWN, CodeEditorLanguage.MARKDOWN);
		assertEquals(expected.keySet(),
			new HashSet<>(com.top_logic.model.search.annotate.CodeEditorLanguage.LANGUAGE_MODES));
		for (Map.Entry<String, CodeEditorLanguage> entry : expected.entrySet()) {
			assertEquals(entry.getKey(), entry.getValue(), provider.language(annotatedWith(entry.getKey())));
		}
		assertEquals(CodeEditorLanguage.JSON, provider.language(annotatedWith("ace/mode/unknown")));
		assertEquals(CodeEditorLanguage.JSON, provider.language(null));
	}

	/**
	 * The format of the provider is read from a class name given as attribute, as well as from a
	 * nested element configuring the format.
	 */
	public void testFormatAttributeAndElementForm() throws ConfigurationException {
		CodeAttributeControlProvider.Config<?> attributeForm = parseProvider(
			"<provider class='" + CodeAttributeControlProvider.class.getName() + "'"
				+ " format='" + JSONFormatProvider.class.getName() + "'"
				+ " language='JSON'/>");
		assertEquals(JSONFormatProvider.class, attributeForm.getFormat().getImplementationClass());
		assertNotNull(new CodeAttributeControlProvider(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			attributeForm));

		CodeAttributeControlProvider.Config<?> elementForm = parseProvider(
			"<provider class='" + CodeAttributeControlProvider.class.getName() + "' language='HTML'>"
				+ "<format class='" + ConfigurationFormatProvider.class.getName() + "'"
				+ " impl='" + TemplateStorageMapping.class.getName() + "'/>"
				+ "</provider>");
		assertEquals(ConfigurationFormatProvider.class, elementForm.getFormat().getImplementationClass());
		assertNotNull(new CodeAttributeControlProvider(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			elementForm));
	}

	private static CodeAttributeControlProvider.Config<?> parseProvider(String xml) throws ConfigurationException {
		return TypedConfiguration.parse("provider", CodeAttributeControlProvider.Config.class,
			CharacterContents.newContent(xml));
	}

	private ReactControl control(String attribute, AbstractFieldModel model) {
		TLStructuredTypePart part = TLModelUtil.findPart(ITEM + TLModelUtil.QUALIFIED_NAME_PART_SEPARATOR + attribute);
		return FieldControlService.getInstance().createFieldControl(_context, part, model);
	}

	private static void assertCodeEditor(ReactControl control, CodeEditorLanguage language) {
		assertTrue("Got " + control.getClass().getName(), control instanceof ReactCodeEditorControl);
		assertEquals(language.clientId(), control.scriptingScalarState().get(ReactCodeEditorControl.LANGUAGE));
	}

	private static CodeAttributeControlProvider provider(CodeEditorLanguage language) {
		CodeAttributeControlProvider.Config<?> config =
			TypedConfiguration.newConfigItem(CodeAttributeControlProvider.Config.class);
		config.update(config.descriptor().getProperty(CodeAttributeControlProvider.Config.LANGUAGE), language);
		return new CodeAttributeControlProvider(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
	}

	private static AnnotationLookup annotatedWith(String mode) {
		com.top_logic.model.search.annotate.CodeEditorLanguage annotation =
			TypedConfiguration.newConfigItem(com.top_logic.model.search.annotate.CodeEditorLanguage.class);
		annotation.update(annotation.descriptor().getProperty(ANNOTATION_VALUE), mode);
		return new AnnotationLookup() {
			@Override
			public <T extends TLAnnotation> T getAnnotation(Class<T> annotationType) {
				return annotationType.isInstance(annotation) ? annotationType.cast(annotation) : null;
			}
		};
	}

	/**
	 * Test suite with the model of the edited attributes and the service resolving the controls.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestCodeAttributeControlProvider.class,
			ServiceTestSetup.createStarterFactoryForModules(getModules(FieldControlService.Module.INSTANCE)));
	}

}
