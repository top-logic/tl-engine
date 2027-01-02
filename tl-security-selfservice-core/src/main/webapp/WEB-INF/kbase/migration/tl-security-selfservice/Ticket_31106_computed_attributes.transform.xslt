<?xml version="1.0" encoding="utf-8" ?>

<!--
	Replaces the computation through navigation steps of the attributes of the module
	"tl.security.selfservice" by a storage class in the stored model (Ticket #31106).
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
				<xsl:when test="$computation='com.top_logic.security.selfservice.model.impl.InvitationImpl#calculateCreatedAt()'">
					<xsl:text>com.top_logic.security.selfservice.model.storage.InvitationCreatedAtStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.security.selfservice.model.impl.InvitationImpl#calculateCreatedBy()'">
					<xsl:text>com.top_logic.security.selfservice.model.storage.InvitationCreatedByStorage</xsl:text>
				</xsl:when>
			</xsl:choose>
		</xsl:variable>
		<xsl:choose>
			<xsl:when test="$class != ''">
				<storage-algorithm>
					<implementation class="{$class}"/>
				</storage-algorithm>
			</xsl:when>
			<xsl:otherwise>
				<xsl:apply-imports/>
			</xsl:otherwise>
		</xsl:choose>
	</xsl:template>
</xsl:stylesheet>
