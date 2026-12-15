<?xml version="1.0" encoding="utf-8" ?>

<xsl:stylesheet
	xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
	xmlns:config="http://www.top-logic.com/ns/config/6.0"
	version="1.0"
>
	<!-- Types nested in a class. -->
	<xsl:template match="*[local-name()='class']/*[local-name()='types']"/>

	<!-- Scope of a generalization. -->
	<xsl:template match="*[local-name()='generalization']/@scope"/>

	<!-- Annotation selecting a type in the scope of an object when creating children. -->
	<xsl:template match="*[local-name()='create-scope']"/>
	<xsl:template match="*[@config:interface='com.top_logic.element.config.annotation.ScopeRef']"/>
	<xsl:template match="*[@class='com.top_logic.element.config.annotation.ScopeRef']"/>

	<!-- standard copy template -->
	<xsl:template match="@*|node()">
		<xsl:copy>
			<xsl:apply-templates select="@*"/>
			<xsl:apply-templates/>
		</xsl:copy>
	</xsl:template>
</xsl:stylesheet>
