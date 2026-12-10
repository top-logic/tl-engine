/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.script;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.base.services.simpleajax.HTMLFragmentProvider;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.config.script.MethodProperty;
import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ScriptImplementations;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.element.meta.kbbased.storage.DocumentStorage;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.ResourceProvider;
import com.top_logic.layout.ToLabel;
import com.top_logic.layout.ToTooltipHtml;
import com.top_logic.layout.TooltipProvider;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.basic.fragments.Fragments;
import com.top_logic.layout.form.component.SelectorComponent;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModule;
import com.top_logic.model.annotate.ui.TLColor;
import com.top_logic.model.annotate.ui.TLDynamicColor;
import com.top_logic.model.annotate.ui.TLLabel;
import com.top_logic.model.annotate.ui.TLTooltip;
import com.top_logic.model.annotate.ui.ToValueColor;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.annotate.ui.ValueColorProvider;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.search.providers.ColumnAdditionalHeaders;
import com.top_logic.model.search.providers.ColorByExpression;
import com.top_logic.model.search.providers.LabelProviderByExpression;
import com.top_logic.model.search.providers.OptionsByExpression;
import com.top_logic.model.search.providers.TooltipProviderByExpression;
import com.top_logic.model.search.tiles.DynamicTilePreviewText;
import com.top_logic.model.search.tiles.ModelBasedTilePreview;
import com.top_logic.model.search.tiles.TilePreviewPartProvider;
import com.top_logic.layout.basic.fragments.ToFragment;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Test case for the conversion of the result of a TL-Script implementing a method with a
 * {@link ScriptConversion} annotation: {@link ValueColorProvider#colorOf(Object)} with
 * {@link ToValueColor}, {@link TooltipProvider#getTooltip(Object)} with {@link ToTooltipHtml} and
 * {@link com.top_logic.model.search.tiles.TilePreviewPartProvider.Text#createPreviewPart(Object)}
 * with {@link ToFragment}.
 *
 * <p>
 * Each script is configured directly at the property of the interface and, for comparison, in the
 * script adapter of the interface.
 * </p>
 */
@SuppressWarnings({ "javadoc", "deprecation" })
public class TestAnnotatedResultConversion extends AbstractSearchExpressionTest {

	private static final ValueColor ROLE = ValueColor.SUCCESS;

	/**
	 * A key of a resource bundle whose text contains markup characters.
	 */
	private static final ResKey KEY_WITH_MARKUP =
		com.top_logic.model.search.expr.config.operations.app.I18NConstants.ERROR_EITHER_SERVICE_OR_CONFIG;

	private static final String PREVIEW_TAG = "preview";

	private static final String HEADERS_TAG = "headers";

	private static final String TOOLTIP_TAG = "tooltip";

	private static final String LABEL_TAG = "label";

	public void testPropertiesAcceptScript() {
		assertAcceptsScript(TLDynamicColor.class, "color-provider");
		assertAcceptsScript(TLTooltip.class, "tooltip-provider");
		assertAcceptsScript(ModelBasedTilePreview.Config.class, ModelBasedTilePreview.Config.LABEL);
		assertAcceptsScript(ModelBasedTilePreview.Config.class, ModelBasedTilePreview.Config.DESCRIPTION);
	}

	private static void assertAcceptsScript(Class<? extends ConfigurationItem> type, String propertyName) {
		PropertyDescriptor property = TypedConfiguration.getConfigurationDescriptor(type).getProperty(propertyName);
		assertNotNull(propertyName, property);
		assertTrue(propertyName, ScriptImplementations.acceptsScript(property));
	}

	public void testColorOfClassifier() throws Exception {
		assertColor(ROLE, "x -> $x", coloredClassifier());
		assertColor(null, "x -> $x", uncoloredClassifier());
	}

	public void testColorByRoleName() throws Exception {
		assertColor(ValueColor.CATEGORY_3, "x -> 'category-3'", "some object");
		assertColor(ValueColor.WARNING, "x -> $x", "warning");
		assertColor(null, "x -> 'support-success'", "some object");
	}

	public void testNoColor() throws Exception {
		assertColor(null, "x -> 42", "some object");
		assertColor(null, "x -> true", "some object");
		assertColor(null, "x -> null", "some object");
		assertColor(null, "x -> $x", null);
	}

	private void assertColor(ValueColor expected, String script, Object value) throws Exception {
		ValueColorProvider direct = colorProvider(script);
		assertTrue(Proxy.isProxyClass(direct.getClass()));
		assertEquals(expected, direct.colorOf(value));

		ColorByExpression.Config config = TypedConfiguration.newConfigItem(ColorByExpression.Config.class);
		TypedConfigUtil.setProperty(config, ColorByExpression.Config.COLOR, parse(script));
		ValueColorProvider adapter = TypedConfigUtil.createInstance(config);
		assertEquals(expected, adapter.colorOf(value));
	}

	private ValueColorProvider colorProvider(String script) throws Exception {
		TLDynamicColor annotation = read(TLDynamicColor.class, TLDynamicColor.TAG_NAME,
			"<" + TLDynamicColor.TAG_NAME + " color-provider=\"" + TagUtil.encodeXMLAttribute(script) + "\"/>");
		return TypedConfigUtil.createInstance(annotation.getColorProvider());
	}

	public void testTooltipPlainString() throws Exception {
		assertTooltip("<b>bold</b>", "x -> $x", "<b>bold</b>");
		assertTooltip("42", "x -> 42", "some object");
		assertTooltip("true", "x -> true", "some object");
	}

	public void testTooltipInternationalized() throws Exception {
		String expected = TagUtil.encodeXML(Resources.getInstance().getString(KEY_WITH_MARKUP));
		assertTrue(expected, expected.contains("&lt;code&gt;"));
		assertTooltip(expected, "x -> $x", KEY_WITH_MARKUP);
	}

	public void testTooltipHtml() throws Exception {
		assertTooltip("<b>a&lt;b</b>", "x -> {{{<b>{$x}</b>}}}", "a<b");
	}

	public void testNoTooltip() throws Exception {
		assertTooltip(null, "x -> null", "some object");
	}

	/**
	 * A script configured directly is also called for <code>null</code>, the script adapter answers
	 * no tooltip for <code>null</code> without calling its script.
	 */
	public void testTooltipOfNull() throws Exception {
		assertEquals("none", tooltipProvider("x -> 'none'").getTooltip(null));
		assertNull(tooltipAdapter("x -> 'none'").getTooltip(null));
	}

	private void assertTooltip(String expected, String script, Object value) throws Exception {
		TooltipProvider direct = tooltipProvider(script);
		assertTrue(Proxy.isProxyClass(direct.getClass()));
		assertEquals(expected, direct.getTooltip(value));
		assertEquals(expected, tooltipAdapter(script).getTooltip(value));
	}

	private TooltipProvider tooltipProvider(String script) throws Exception {
		TLTooltip annotation = read(TLTooltip.class, TOOLTIP_TAG,
			"<" + TOOLTIP_TAG + " tooltip-provider=\"" + TagUtil.encodeXMLAttribute(script) + "\"/>");
		return TypedConfigUtil.createInstance(annotation.getTooltipProvider());
	}

	private TooltipProvider tooltipAdapter(String script) throws Exception {
		@SuppressWarnings("rawtypes")
		TooltipProviderByExpression.Config config =
			TypedConfiguration.newConfigItem(TooltipProviderByExpression.Config.class);
		TypedConfigUtil.setProperty(config, "tooltip", parse(script));
		@SuppressWarnings("unchecked")
		PolymorphicConfiguration<TooltipProvider> adapterConfig = config;
		return TypedConfigUtil.createInstance(adapterConfig);
	}

	public void testLabel() throws Exception {
		assertLabel("<b>bold</b>", "x -> $x", "<b>bold</b>");
		assertLabel("42", "x -> 42", "some object");
		assertLabel("1.5", "x -> 1.5", "some object");
		assertLabel("true", "x -> true", "some object");
		assertLabel(Resources.getInstance().getString(KEY_WITH_MARKUP), "x -> $x", KEY_WITH_MARKUP);
		assertLabel(MetaLabelProvider.INSTANCE.getLabel(ROLE), "x -> $x", ROLE);
		assertLabel("a", "x -> list($x)", "a");
	}

	/**
	 * The converter of the method replaces a <code>null</code> result with the empty label.
	 */
	public void testEmptyLabel() throws Exception {
		assertLabel("", "x -> null", "some object");
		assertLabel("", "x -> list()", "some object");
	}

	/**
	 * A script configured directly is also called for <code>null</code>, the script adapter answers
	 * no label for <code>null</code> without calling its script.
	 */
	public void testLabelOfNull() throws Exception {
		assertEquals("none", labelProvider("x -> 'none'").getLabel(null));
		assertNull(labelAdapter("x -> 'none'").getLabel(null));
	}

	/**
	 * The label method of a sub interface of {@link LabelProvider} implemented by scripts has the
	 * conversion of the method it inherits.
	 */
	public void testLabelOfResourceProvider() throws Exception {
		ScriptImplementationType type = ScriptImplementationType.of(ResourceProvider.class);
		MethodProperty label = type.getMethods().stream()
			.filter(method -> method.getMethod().getName().equals("getLabel")).findFirst().get();
		assertSame(ToLabel.INSTANCE, ScriptImplementation.resultConverter(ResourceProvider.class, label.getMethod()));
	}

	private void assertLabel(String expected, String script, Object value) throws Exception {
		LabelProvider direct = labelProvider(script);
		assertTrue(Proxy.isProxyClass(direct.getClass()));
		assertEquals(expected, direct.getLabel(value));
		assertEquals("Called as mapping.", expected, direct.map(value));
		assertEquals(expected, labelAdapter(script).getLabel(value));
	}

	/**
	 * The label provider of a {@link TLLabel} annotation implemented by the given script, evaluated
	 * without security like the script adapter.
	 */
	private LabelProvider labelProvider(String script) throws Exception {
		TLLabel annotation = read(TLLabel.class, LABEL_TAG,
			"<" + LABEL_TAG + "><label-provider " + WithScriptSecurity.WITHOUT_SECURITY + "=\"true\" get-label=\""
				+ TagUtil.encodeXMLAttribute(script) + "\"/></" + LABEL_TAG + ">");
		return TypedConfigUtil.createInstance(annotation.getLabelProvider());
	}

	private LabelProvider labelAdapter(String script) throws Exception {
		@SuppressWarnings("rawtypes")
		LabelProviderByExpression.Config config =
			TypedConfiguration.newConfigItem(LabelProviderByExpression.Config.class);
		TypedConfigUtil.setProperty(config, LabelProviderByExpression.Config.LABEL, parse(script));
		@SuppressWarnings("unchecked")
		PolymorphicConfiguration<LabelProvider> adapterConfig = config;
		return TypedConfigUtil.createInstance(adapterConfig);
	}

	/**
	 * The properties the deprecated script adapters for labels and attribute value locators are
	 * configured at accept a script.
	 */
	public void testLabelAndLocatorPropertiesAcceptScript() {
		assertAcceptsScript(TLLabel.class, "label-provider");
		assertAcceptsScript(OptionsByExpression.Config.class, OptionsByExpression.Config.OPTION_LABELS);
		assertAcceptsScript(SelectorComponent.Config.class, SelectorComponent.Config.OPTION_LABEL_PROVIDER);
		assertAcceptsScript(DocumentStorage.TLFolderLocation.class, "value");
	}

	public void testPreviewText() throws Exception {
		assertPreviewText("a&lt;b", "x -> $x", "a<b");
		assertPreviewText("<b>a&lt;b</b>", "x -> {{{<b>{$x}</b>}}}", "a<b");

		String text = Resources.getInstance().getString(KEY_WITH_MARKUP);
		assertPreviewText(TagUtil.encodeXML(text), "x -> $x", KEY_WITH_MARKUP);
	}

	/**
	 * The converter of the method also receives a <code>null</code> result.
	 */
	public void testEmptyPreviewText() throws Exception {
		ModelBasedTilePreview.Config preview = preview("x -> null");
		assertSame(Fragments.empty(), text(preview.getLabel()).createPreviewPart("some object"));
		assertSame(Fragments.empty(), text(preview.getDescription()).createPreviewPart("some object"));
		assertSame(Fragments.empty(), previewAdapter("x -> null").createPreviewPart("some object"));
	}

	/**
	 * The content of a preview has no annotated conversion, the result of its script is converted
	 * to the return type of the method.
	 */
	public void testPreviewContentNotConverted() throws Exception {
		ModelBasedTilePreview.Config preview = read(ModelBasedTilePreview.Config.class, PREVIEW_TAG,
			"<" + PREVIEW_TAG + " class=\"" + ModelBasedTilePreview.class.getName() + "\">"
				+ "<" + ModelBasedTilePreview.Config.CONTENT_PREVIEW + ">x -&gt; $x</"
				+ ModelBasedTilePreview.Config.CONTENT_PREVIEW + ">"
				+ "</" + PREVIEW_TAG + ">");
		TilePreviewPartProvider.Content content = TypedConfigUtil.createInstance(preview.getContentPreview());

		HTMLFragment fragment = Fragments.text("a<b");
		assertSame(fragment, content.createPreviewPart(fragment));
		assertNull(content.createPreviewPart(null));
		try {
			content.createPreviewPart("a<b");
			fail("A string is no fragment.");
		} catch (TopLogicException ex) {
			// Expected.
		}
	}

	/**
	 * An additional header of a table column is a script: it receives the model only, a fragment it
	 * creates is used as it is and every other value is displayed with its renderer.
	 */
	public void testFragmentProviderScript() throws Exception {
		assertAcceptsScript(ColumnAdditionalHeaders.Config.class, ColumnAdditionalHeaders.Config.ADDITIONAL_HEADERS);

		ColumnAdditionalHeaders.Config<?> headers = read(ColumnAdditionalHeaders.Config.class, HEADERS_TAG,
			"<" + HEADERS_TAG + "><" + ColumnAdditionalHeaders.Config.ADDITIONAL_HEADERS + ">"
				+ "<additionalHeader create-fragment=\"" + TagUtil.encodeXMLAttribute("model -> {{{<b>{$model}</b>}}}") + "\"/>"
				+ "<additionalHeader create-fragment=\"model -> $model\"/>"
				+ "<additionalHeader create-fragment=\"null\"/>"
				+ "</" + ColumnAdditionalHeaders.Config.ADDITIONAL_HEADERS + "></" + HEADERS_TAG + ">");
		List<HTMLFragmentProvider> providers =
			TypedConfiguration.getInstanceList(new DefaultInstantiationContext(new AssertProtocol()),
				headers.getAdditionalHeaders());

		assertEquals("<b>a&lt;b</b>", html(providers.get(0).createFragment("a<b", "style")));
		assertEquals("Java implementation of the default overload.", "<b>a&lt;b</b>",
			html(providers.get(0).createFragment("a<b")));
		assertEquals("a&lt;b", html(providers.get(1).createFragment("a<b", null)));
		assertSame(Fragments.empty(), providers.get(2).createFragment("a<b", null));

		HTMLFragment fragment = Fragments.text("x");
		assertSame("A fragment is used as it is.", fragment, providers.get(1).createFragment(fragment, null));

		ScriptImplementationType type = ScriptImplementationType.of(HTMLFragmentProvider.class);
		assertEquals("The style is not passed.", List.of(0), type.getFunctionalMethod().getScriptParameters());
	}

	private void assertPreviewText(String expected, String script, Object model) throws Exception {
		ModelBasedTilePreview.Config preview = preview(script);
		TilePreviewPartProvider.Text label = text(preview.getLabel());
		assertTrue(Proxy.isProxyClass(label.getClass()));
		assertEquals(expected, html(label.createPreviewPart(model)));
		assertEquals(expected, html(text(preview.getDescription()).createPreviewPart(model)));
		assertEquals(expected, html(previewAdapter(script).createPreviewPart(model)));
	}

	/**
	 * A preview with the given script as label in element form and as description in attribute
	 * form.
	 */
	private ModelBasedTilePreview.Config preview(String script) throws Exception {
		return read(ModelBasedTilePreview.Config.class, PREVIEW_TAG,
			"<" + PREVIEW_TAG + " class=\"" + ModelBasedTilePreview.class.getName() + "\" "
				+ ModelBasedTilePreview.Config.DESCRIPTION + "=\"" + TagUtil.encodeXMLAttribute(script) + "\">"
				+ "<" + ModelBasedTilePreview.Config.LABEL + "><![CDATA[\n\t" + script + "\n]]></"
				+ ModelBasedTilePreview.Config.LABEL + ">"
				+ "</" + PREVIEW_TAG + ">");
	}

	private static TilePreviewPartProvider.Text text(
			PolymorphicConfiguration<? extends TilePreviewPartProvider.Text> config) {
		return TypedConfigUtil.createInstance(config);
	}

	private TilePreviewPartProvider.Text previewAdapter(String script) throws Exception {
		DynamicTilePreviewText.Config config = TypedConfiguration.newConfigItem(DynamicTilePreviewText.Config.class);
		TypedConfigUtil.setProperty(config, "text", parse(script));
		return TypedConfigUtil.createInstance(config);
	}

	private static String html(HTMLFragment fragment) throws IOException {
		try (TagWriter out = new TagWriter()) {
			fragment.write(DefaultDisplayContext.getDisplayContext(), out);
			return out.toString();
		}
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

	private TLClassifier coloredClassifier() {
		TLColor color = TypedConfiguration.newConfigItem(TLColor.class);
		color.setRole(ROLE);

		TLClassifier result = uncoloredClassifier();
		result.setAnnotation(color);
		return result;
	}

	private TLClassifier uncoloredClassifier() {
		TLModelImpl model = new TLModelImpl();
		model.addCoreModule();
		TLModule module = TLModelUtil.addModule(model, "test");
		TLEnumeration status = TLModelUtil.addEnumeration(module, "Status");
		return TLModelUtil.addClassifier(status, "closed");
	}

	public static Test suite() {
		return suite(TestAnnotatedResultConversion.class);
	}

}
