/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.dynamic;

import java.util.Map;

import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.layout.form.values.edit.annotation.MultiLine;
import com.top_logic.layout.form.values.edit.annotation.PropertyEditor;
import com.top_logic.layout.form.values.edit.editor.PlainEditor;
import com.top_logic.model.search.expr.config.dom.Expr;

/**
 * Configuration for a dynamic MCP resource template that uses TL-Script expressions.
 *
 * <p>
 * Defines a resource template with static metadata (name, title, description, MIME type)
 * and dynamic content generation through a TL-Script expression. The script receives
 * parameters extracted from the resource URI template.
 * </p>
 *
 * <p>
 * Example configuration:
 * </p>
 * <pre>
 * &lt;resource-template class="com.top_logic.ai.mcp.server.dynamic.ConfigurableResourceTemplate"
 *     uri-template="myapp://data/{itemId}"
 *     name="item-data-{itemId}"
 *     title="Item Data"
 *     description="Retrieve data for a specific item"
 *     mime-type="application/json"&gt;
 *     &lt;content&gt;
 *         &lt;!-- TL-Script expression to compute resource content --&gt;
 *         &lt;!-- Parameters from URI are available as variables --&gt;
 *         itemId -> $item.toJson()
 *     &lt;/content&gt;
 * &lt;/resource-template&gt;
 * </pre>
 *
 * @author Bernhard Haumacher
 */
@DisplayOrder({
	ResourceTemplateConfig.TITLE,
	ResourceTemplateConfig.DESCRIPTION,
	ResourceTemplateConfig.URI_TEMPLATE,
	ResourceTemplateConfig.NAME,
	ResourceTemplateConfig.CONTENT,
	ResourceTemplateConfig.MIME_TYPE,
})
public interface ResourceTemplateConfig extends PolymorphicConfiguration<ConfigurableResourceTemplate> {

	/**
	 * Configuration property name for URI template.
	 *
	 * @see #getUriTemplate()
	 */
	String URI_TEMPLATE = "uri-template";

	/**
	 * Configuration property name for resource name template.
	 *
	 * @see #getName()
	 */
	String NAME = "name";

	/**
	 * Configuration property name for resource title.
	 *
	 * @see #getTitle()
	 */
	String TITLE = "title";

	/**
	 * Configuration property name for resource description.
	 *
	 * @see #getDescription()
	 */
	String DESCRIPTION = "description";

	/**
	 * Configuration property name for MIME type.
	 *
	 * @see #getMimeType()
	 */
	String MIME_TYPE = "mime-type";

	/**
	 * Configuration property name for content expression.
	 *
	 * @see #getContent()
	 */
	String CONTENT = "content";

	/**
	 * The address by which a client reads the resource. A part in curly braces is a parameter that
	 * the client fills in. Example: <code>myapp://data/{itemId}</code>
	 *
	 * @implNote A URI template. The parameters are extracted from the URI of a request and passed
	 *           to the {@link #getContent() content expression}.
	 */
	@Name(URI_TEMPLATE)
	@Label("Address")
	@Mandatory
	String getUriTemplate();

	/**
	 * The name of the resource that a client displays. It can contain the parameters of the
	 * {@link #getUriTemplate() address}. Example: <code>item-{itemId}</code>
	 */
	@Name(NAME)
	@Mandatory
	String getName();

	/**
	 * The title of the resource that a person reads in the client. Empty: the client displays the
	 * {@link #getName() name}.
	 */
	@Name(TITLE)
	@Nullable
	String getTitle();

	/**
	 * What the resource contains and which parameters it expects, written for the AI model of the
	 * client.
	 */
	@Name(DESCRIPTION)
	@Nullable
	@MultiLine
	String getDescription();

	/**
	 * The format of the content, for example <code>application/json</code>, <code>text/plain</code>
	 * or <code>text/markdown</code>. Empty derives the format from the result of the
	 * {@link #getContent() content expression}.
	 */
	@Name(MIME_TYPE)
	@Nullable
	String getMimeType();

	/**
	 * The TL-Script expression that computes the content, with the rights of the signed-in person.
	 * The parameters of the {@link #getUriTemplate() address} are variables of the expression: the
	 * expression reads the parameter <code>itemId</code> as <code>$itemId</code>.
	 *
	 * @implNote The expression is wrapped in a function that declares parameters matching the
	 *           parameter names of the URI template. If the URI template is
	 *           <code>myapp://item/{itemId}/version/{version}</code> and a request comes for
	 *           <code>myapp://item/12345/version/v2</code>, the expression is executed as if wrapped
	 *           in <code>itemId -&gt; version -&gt; expression</code>, where <code>$itemId</code> has
	 *           the value <code>"12345"</code> and <code>$version</code> the value
	 *           <code>"v2"</code>.
	 *
	 *           <p>
	 *           The expression can return different types, which are handled as follows:
	 *           </p>
	 *           <ul>
	 *           <li>{@link java.util.Collection} - Each element is converted to a separate
	 *           {@link com.top_logic.ai.mcp.server.publication.McpResourceContents resource contents}
	 *           item in the result list, allowing a single resource template to return multiple
	 *           resource contents</li>
	 *           <li>{@link com.top_logic.basic.io.binary.BinaryDataSource} - Content type is checked:
	 *           text-based types (e.g., {@code text/*}, {@code application/json},
	 *           {@code application/xml}) are served as text, while binary types (e.g.,
	 *           {@code application/pdf}, {@code image/*}) are base64-encoded and served as blob</li>
	 *           <li>{@link Map} - Serialized as JSON with {@code application/json} content type</li>
	 *           <li>{@link com.top_logic.base.services.simpleajax.HTMLFragment} - Rendered to HTML
	 *           string with {@code text/html} content type</li>
	 *           <li>Any other value - Converted to string using {@code toString()} with
	 *           {@code text/plain} content type</li>
	 *           </ul>
	 *
	 *           <p>
	 *           A MIME type that is configured with {@link #getMimeType()} overrides the default
	 *           content type for the return type.
	 *           </p>
	 *
	 *           <p>
	 *           Example that returns a map, which is serialized as JSON:
	 *           </p>
	 *
	 *           <pre>
	 * map("id" -&gt; $itemId, "data" -&gt; $myService.getItem($itemId))
	 * </pre>
	 */
	@Name(CONTENT)
	@Mandatory
	@PropertyEditor(PlainEditor.class)
	@Constraint(value = CheckWithTemplateParams.class, args = @Ref(URI_TEMPLATE))
	Expr getContent();
}
