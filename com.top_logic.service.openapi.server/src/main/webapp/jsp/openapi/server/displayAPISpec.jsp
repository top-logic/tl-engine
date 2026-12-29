<%@page import="com.top_logic.service.openapi.server.OpenApiServer"
%><%@page import="com.top_logic.basic.io.FileCompiler"
%><%@page import="com.top_logic.basic.NoProtocol"
%><%@page import="com.top_logic.basic.Protocol"
%><%@page import="com.top_logic.basic.xml.TagUtil"
%><%@taglib uri="basic" prefix="basic"
%><%@page extends="com.top_logic.util.NoContextJspBase"
%><%@page language="java" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" session="false"
%><%!
private String swaggerResource(String ressource) {
	String webJar = "webjar:org.webjars.npm/swagger-ui-dist:/webjars/swagger-ui-dist:";
	Protocol log = NoProtocol.INSTANCE;
	return FileCompiler.resolveResourcePath(log, webJar + ressource);
}
%><basic:html>
	<head>
		<link
			href="<%= request.getContextPath() + swaggerResource("swagger-ui.css") %>"
			rel="stylesheet"
		/>
	</head>

	<body>
		<section id="swagger-ui"
			class="section"
		>
		</section>

		<script
			src="<%= request.getContextPath() + swaggerResource("swagger-ui-bundle.js") %>"
			type="text/javascript"
		>
		</script>

		<script type="text/javascript">
  window.onload = () => {
    window.ui = SwaggerUIBundle({
      url: '<%TagUtil.writeDirectJsStringContent(out, request.getContextPath() + request.getParameter(OpenApiServer.API_URL_PARAM));%>',
      dom_id: '#swagger-ui',
    });
  };
		</script>
	</body>
</basic:html>