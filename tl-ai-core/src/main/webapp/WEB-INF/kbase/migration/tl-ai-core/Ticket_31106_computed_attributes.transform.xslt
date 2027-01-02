<?xml version="1.0" encoding="utf-8" ?>

<!--
	Replaces the computation through navigation steps of the attributes of the module "tl.ai.mcp" by
	a storage class or a TL-Script in the stored model (Ticket #31106).
-->
<xsl:stylesheet
	xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
	version="1.0"
>
	<xsl:import href="/WEB-INF/kbase/migration/tl-element/derived-storage.import.xslt"/>

	<xsl:template match="storage-algorithm"
		mode="replacement"
	>
		<xsl:param name="computation"/>
		<xsl:variable name="class">
			<xsl:choose>
				<xsl:when test="$computation='com.top_logic.ai.core.mcp.McpSignInConnectionImpl#connectionName()'">
					<xsl:text>com.top_logic.ai.core.mcp.McpSignInNameStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.ai.core.mcp.McpSignInConnectionImpl#connectionKind()'">
					<xsl:text>com.top_logic.ai.core.mcp.McpSignInKindStorage</xsl:text>
				</xsl:when>
			</xsl:choose>
		</xsl:variable>
		<xsl:variable name="query">
			<xsl:choose>
				<xsl:when test="$computation='com.top_logic.ai.core.mcp.McpSignInConnectionImpl#getPerson()'">
					<xsl:text>x -> $x.get(`tl.ai.mcp:McpSignIn#person`)</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.ai.core.mcp.McpSignInConnectionImpl#getCreatedAt()'">
					<xsl:text>x -> $x.get(`tl.ai.mcp:McpSignIn#createdAt`)</xsl:text>
				</xsl:when>
			</xsl:choose>
		</xsl:variable>
		<xsl:choose>
			<xsl:when test="$class != ''">
				<storage-algorithm>
					<implementation class="{$class}"/>
				</storage-algorithm>
			</xsl:when>
			<xsl:when test="$query != ''">
				<storage-algorithm>
					<query expr="{$query}"/>
				</storage-algorithm>
			</xsl:when>
			<xsl:otherwise>
				<xsl:apply-imports/>
			</xsl:otherwise>
		</xsl:choose>
	</xsl:template>
</xsl:stylesheet>
