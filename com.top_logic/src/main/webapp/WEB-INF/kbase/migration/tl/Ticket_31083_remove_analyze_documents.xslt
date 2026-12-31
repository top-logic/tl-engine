<?xml version="1.0" encoding="utf-8" ?>

<xsl:stylesheet
	xmlns:config="http://www.top-logic.com/ns/config/6.0"
	xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
	version="1.0"
>
	<!-- The template the processed arguments belong to. -->
	<xsl:param name="template"/>

	<!-- The arguments of the stored layout itself: an application's own template may have an argument of the same name. -->
	<xsl:template match="/arguments/@analyzeDocuments">
		<xsl:if test="$template != 'commons/webfolder/documents.template.xml'">
			<xsl:copy/>
		</xsl:if>
	</xsl:template>

	<!-- A nested call of the folder template. -->
	<xsl:template match="config:template-call[@template = 'commons/webfolder/documents.template.xml']/arguments/@analyzeDocuments"/>

	<!-- The option of a folder component that is configured without a template. -->
	<xsl:template match="*[@class = 'com.top_logic.common.webfolder.ui.WebFolderComponent' or @class = 'com.top_logic.common.folder.ui.FolderComponent']/@analyzeDocuments"/>

	<!-- standard copy template -->
	<xsl:template match="@* | node()">
		<xsl:copy>
			<xsl:apply-templates select="@* | node()"/>
		</xsl:copy>
	</xsl:template>
</xsl:stylesheet>