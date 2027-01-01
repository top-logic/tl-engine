<?xml version="1.0" encoding="utf-8" ?>

<!--
	Replaces the computation through navigation steps of the attributes of the modules of tl-demo by
	a TL-Script in the stored model (Ticket #31106).

	The folder of the documents of
	"DemoTypes:DemoTypes.A" and "DemoPlain:DemoPlain.A" is stated by the annotation that the
	migration adds to these attributes.
-->
<xsl:stylesheet
	xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
	version="1.0"
>
	<xsl:import href="/WEB-INF/kbase/migration/tl-element/derived-storage.import.xslt"/>

	<!-- Names of the attributes of "DemoTypes:DemoTypes.A" that a part of an object takes from its parent. -->
	<xsl:variable name="parentAttributes"
		select="' account binary boolean booleanMandatory booleanNullable booleanRadio booleanRadioMandatory booleanRadioNullable booleanSelect booleanSelectMandatory booleanSelectNullable booleanWithAttributeSecurity checklist checklistMulti checklistSingle classificationMulti classificationMultiDropdown classificationSingle classificationSinglePopup classificationUnorderedMulti classificationUnorderedMultiDropdown classificationUnorderedMultiRadio classificationUnorderedMultiRadioInline classificationUnorderedSingle classificationUnorderedSinglePopup classificationUnorderedSingleRadio classificationUnorderedSingleRadioInline collection comments complexCountry complexLanguage complexUnit contact createdBy createdDate date date2 dateTime document encryptedLong float floatConstraint floatDefault floatPercent gallery historicWrapper html i18NHTMLNormal i18NStringMultiLine i18NStringNormal i18NStringShortLength inlineReference intConstraint list long longConstraint modifiedBy modifiedDate person priorityTable responsible singleStructure string stringHidden stringLengthConstraint stringSet stringWithAttributeSecurity structure text time typedSetOrdered typedSetUnordered typedWrapper typedWrapperC typedWrapperFiltered typedWrapperGenerated untypedWrapper webFolder '"
	/>

	<xsl:template match="storage-algorithm"
		mode="replacement"
	>
		<xsl:param name="computation"/>
		<xsl:variable name="parentAttribute">
			<xsl:choose>
				<xsl:when test="starts-with($computation, 'parent()/(DemoTypes:DemoTypes.A)/')">
					<xsl:value-of select="substring-after($computation, 'parent()/(DemoTypes:DemoTypes.A)/')"/>
				</xsl:when>
				<xsl:when test="starts-with($computation, 'parent()/')">
					<xsl:value-of select="substring-after($computation, 'parent()/')"/>
				</xsl:when>
			</xsl:choose>
		</xsl:variable>
		<xsl:variable name="query">
			<xsl:choose>
				<xsl:when test="$computation='com.top_logic.model.TLObject#tCreator()' or $computation='com.top_logic.knowledge.wrap.Wrapper#getCreator()' or $computation='com.top_logic.demo.model.types.DemoTypesA#tCreator()' or $computation='com.top_logic.demo.model.types.DemoTypesA#getCreator()' or $computation='com.top_logic.demo.model.plain.wrap.A#tCreator()' or $computation='com.top_logic.demo.model.plain.wrap.A#getCreator()'">
					<xsl:text>x -&gt; $x.createRevision().get(`tl.core:Revision#author`)</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.model.TLObject#tCreationDate()' or $computation='com.top_logic.knowledge.wrap.Wrapper#getCreated()' or $computation='com.top_logic.demo.model.types.DemoTypesA#tCreationDate()' or $computation='com.top_logic.demo.model.types.DemoTypesA#getCreated()' or $computation='com.top_logic.demo.model.plain.wrap.A#tCreationDate()' or $computation='com.top_logic.demo.model.plain.wrap.A#getCreated()'">
					<xsl:text>x -&gt; $x.createRevision().get(`tl.core:Revision#date`)</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.model.TLObject#tLastModifier()' or $computation='com.top_logic.knowledge.wrap.Wrapper#getModifier()' or $computation='com.top_logic.demo.model.types.DemoTypesA#tLastModifier()' or $computation='com.top_logic.demo.model.types.DemoTypesA#getModifier()' or $computation='com.top_logic.demo.model.plain.wrap.A#tLastModifier()' or $computation='com.top_logic.demo.model.plain.wrap.A#getModifier()'">
					<xsl:text>x -&gt; $x.modifiedRevision().get(`tl.core:Revision#author`)</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='com.top_logic.model.TLObject#tLastModificationDate()' or $computation='com.top_logic.knowledge.wrap.Wrapper#getModified()' or $computation='com.top_logic.demo.model.types.DemoTypesA#tLastModificationDate()' or $computation='com.top_logic.demo.model.types.DemoTypesA#getModified()' or $computation='com.top_logic.demo.model.plain.wrap.A#tLastModificationDate()' or $computation='com.top_logic.demo.model.plain.wrap.A#getModified()'">
					<xsl:text>x -&gt; $x.modifiedRevision().get(`tl.core:Revision#date`)</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='override'">
					<xsl:text>x -&gt; $x.get(`tl.demo.aspect:A#override`)</xsl:text>
				</xsl:when>
				<xsl:when test="$computation='self()'">
					<xsl:text>x -&gt; $x</xsl:text>
				</xsl:when>
			</xsl:choose>
		</xsl:variable>
		<xsl:choose>
			<xsl:when test="$computation='-DemoTypes:DemoTypes.A#structure' or $computation='-DemoTypes:DemoTypes.A#typedWrapperC' or $computation='-DemoPlain:DemoPlain.A#typedWrapper'">
				<!--
					The processors of the migration remove the script from the inverse references: Without a
					storage algorithm, they have the same value.
				-->
				<storage-algorithm>
					<query expr="x -&gt; $x.referers(`{substring-after($computation, '-')}`)"/>
				</storage-algorithm>
			</xsl:when>
			<xsl:when test="$parentAttribute != '' and contains($parentAttributes, concat(' ', $parentAttribute, ' '))">
				<storage-algorithm>
					<query expr="x -&gt; $x.container().get(`DemoTypes:DemoTypes.A#{$parentAttribute}`)"/>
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

	<xsl:template match="storage-algorithm[document-storage/@folder-path='webFolder']"/>
</xsl:stylesheet>
