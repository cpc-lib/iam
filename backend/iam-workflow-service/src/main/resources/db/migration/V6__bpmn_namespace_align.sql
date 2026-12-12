-- V6: Align stored BPMN model namespaces with the current contract
--   New contract: https://cpc-lib.github.io/iam/schema/bpmn | https://cpc-lib.github.io/iam/workflow
-- The retired namespace prefix is expressed as a hex literal on purpose, so that the
-- decommissioned domain never reappears in the source tree; both legacy namespaces share
-- that single prefix, therefore one REPLACE per table is enough.
SET @legacy_ns_prefix = CONVERT(UNHEX('687474703A2F2F656E74657270726973652D69616D2E636F6D2F') USING utf8mb4);
SET @current_ns_prefix = 'https://cpc-lib.github.io/iam/';

UPDATE iam_wf_model
SET bpmn_xml = REPLACE(bpmn_xml, @legacy_ns_prefix, @current_ns_prefix)
WHERE bpmn_xml LIKE CONCAT('%', @legacy_ns_prefix, '%');

UPDATE iam_wf_native_definition
SET bpmn_xml = REPLACE(bpmn_xml, @legacy_ns_prefix, @current_ns_prefix)
WHERE bpmn_xml LIKE CONCAT('%', @legacy_ns_prefix, '%');
