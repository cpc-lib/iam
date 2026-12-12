package cc.ivera.iam.workflow.domain.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BpmnSecurityValidatorTest {

    private final BpmnSecurityValidator validator = new BpmnSecurityValidator();

    @Test
    void acceptsValidSafeApprovalBpmn() {
        String xml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL"
                                  xmlns:flowable="http://flowable.org/bpmn"
                                  xmlns:iam="https://cpc-lib.github.io/iam/schema/bpmn"
                                  targetNamespace="https://cpc-lib.github.io/iam/workflow">
                  <bpmn:process id="role_assign_flow" name="角色审批流" isExecutable="true">
                    <bpmn:startEvent id="start"/>
                    <bpmn:exclusiveGateway id="gw1"/>
                    <bpmn:userTask id="deptLead" name="直属主管" iam:approvalMode="OR_SIGN" iam:assigneeStrategy="DEPT_LEADER">
                      <bpmn:multiInstanceLoopCharacteristics isSequential="false"
                          flowable:collection="${iamAssigneeResolver.resolve(execution)}"
                          flowable:elementVariable="nodeAssignee">
                        <bpmn:completionCondition>${iamCountersign.isCompleted(execution)}</bpmn:completionCondition>
                      </bpmn:multiInstanceLoopCharacteristics>
                    </bpmn:userTask>
                    <bpmn:endEvent id="end"/>
                    <bpmn:sequenceFlow id="f1" sourceRef="start" targetRef="gw1"/>
                    <bpmn:sequenceFlow id="f2" sourceRef="gw1" targetRef="deptLead">
                      <bpmn:conditionExpression>${durationHours > 168}</bpmn:conditionExpression>
                    </bpmn:sequenceFlow>
                    <bpmn:sequenceFlow id="f3" sourceRef="deptLead" targetRef="end"/>
                  </bpmn:process>
                </bpmn:definitions>
                """;
        var result = validator.validate(xml);
        assertThat(result.valid()).isTrue();
        assertThat(result.errors()).isEmpty();
    }

    @Test
    void blocksXxeScriptTaskAndMaliciousExpression() {
        String xxe = "<!DOCTYPE foo [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]><bpmn:definitions/>";
        assertThat(validator.validate(xxe).valid()).isFalse();

        String scriptXml = """
                <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL">
                  <bpmn:process id="evil" isExecutable="true">
                    <bpmn:startEvent id="s"/>
                    <bpmn:scriptTask id="st" scriptFormat="groovy"><bpmn:script>println 1</bpmn:script></bpmn:scriptTask>
                    <bpmn:endEvent id="e"/>
                  </bpmn:process>
                </bpmn:definitions>
                """;
        var scriptRes = validator.validate(scriptXml);
        assertThat(scriptRes.valid()).isFalse();
        assertThat(scriptRes.errors()).anyMatch(err -> err.contains("scriptTask"));

        String exprInject = """
                <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL">
                  <bpmn:process id="evil2" isExecutable="true">
                    <bpmn:startEvent id="s"/>
                    <bpmn:endEvent id="e"/>
                    <bpmn:sequenceFlow id="f1" sourceRef="s" targetRef="e">
                      <bpmn:conditionExpression>${''.getClass().forName('java.lang.Runtime')}</bpmn:conditionExpression>
                    </bpmn:sequenceFlow>
                  </bpmn:process>
                </bpmn:definitions>
                """;
        assertThat(validator.validate(exprInject).valid()).isFalse();
    }
}
