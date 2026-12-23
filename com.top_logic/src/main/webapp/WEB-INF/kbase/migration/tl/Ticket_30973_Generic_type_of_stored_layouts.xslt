<?xml version="1.0" encoding="utf-8" ?>

<xsl:stylesheet
	xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
	version="1.0"
>
	<!-- The type of the stored layout configurations. -->
	<xsl:template match="metaobject[@object_name='LayoutConfigurations']//storage/@config-interface">
		<xsl:attribute name="config-interface">com.top_logic.basic.config.PolymorphicConfiguration</xsl:attribute>
	</xsl:template>

	<!-- standard copy template -->
	<xsl:template match="@* | node()">
		<xsl:copy>
			<xsl:apply-templates select="@* | node()"/>
		</xsl:copy>
	</xsl:template>
</xsl:stylesheet>