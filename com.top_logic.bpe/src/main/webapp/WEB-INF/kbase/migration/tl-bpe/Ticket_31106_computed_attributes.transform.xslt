<?xml version="1.0" encoding="utf-8" ?>

<!--
	Replaces the computation through navigation steps of the attributes of the modules of tl-bpe by
	a storage class in the stored model (Ticket #31106).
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
				<xsl:when test="$computation='com.top_logic.bpe.execution.model.impl.ProcessExecutionImpl#calculateUserRelevantTokens()'">
					<xsl:text>com.top_logic.bpe.execution.model.storage.ProcessExecutionUserRelevantTokensStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.bpe.execution.model.impl.ProcessExecutionImpl#calculateDurationInMinutes()'">
					<xsl:text>com.top_logic.bpe.execution.model.storage.ProcessExecutionDurationStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.bpe.execution.model.impl.ProcessExecutionImpl#calculateCreatedBy()'">
					<xsl:text>com.top_logic.bpe.execution.model.storage.ProcessExecutionCreatedByStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.bpe.execution.model.impl.ProcessExecutionImpl#calculateCreatedByContact()'">
					<xsl:text>com.top_logic.bpe.execution.model.storage.ProcessExecutionCreatedByContactStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.bpe.execution.model.impl.TokenImpl#tCreationDate()' or $computation='com.top_logic.bpe.execution.model.impl.TokenImpl#getCreated()'">
					<xsl:text>com.top_logic.element.meta.kbbased.storage.CreationDateStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.bpe.execution.model.impl.TokenImpl#calculateUserRelevant()'">
					<xsl:text>com.top_logic.bpe.execution.model.storage.TokenUserRelevantStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.bpe.execution.model.impl.TokenImpl#calculateActive()'">
					<xsl:text>com.top_logic.bpe.execution.model.storage.TokenActiveStorage</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.bpe.execution.model.impl.TokenImpl#calculateDurationInMinutes()'">
					<xsl:text>com.top_logic.bpe.execution.model.storage.TokenDurationStorage</xsl:text>
				</xsl:when>
			</xsl:choose>
		</xsl:variable>
		<xsl:choose>
			<xsl:when test="$computation='com.top_logic.bpe.execution.model.impl.TokenImpl#calculateLabel()' or $computation='com.top_logic.bpe.execution.model.impl.TokenImpl#calculateDynamicActors()' or $computation='com.top_logic.bpe.bpml.model.impl.TimerEventDefinitionImpl#calculateDelayInMillis()'">
				<!-- Attribute that the migration "Ticket_28310_workflow_upgrade" deletes. -->
			</xsl:when>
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
