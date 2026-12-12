package cc.ivera.iam.workflow.infrastructure.flowable;

import org.flowable.engine.HistoryService;
import org.flowable.engine.history.HistoricProcessInstance;
import org.flowable.variable.api.history.HistoricVariableInstance;

/**
 * Small pure helpers shared by the Flowable adapter and its read model: final status resolution,
 * numeric coercion and business exception unwrapping.
 */
final class FlowableEngineSupport {

    private FlowableEngineSupport() {
    }

    static String resolveFinalStatus(HistoryService historyService, String processInstanceId, String defaultStatus) {
        HistoricProcessInstance hpi = historyService.createHistoricProcessInstanceQuery()
                .processInstanceId(processInstanceId)
                .singleResult();
        if (hpi != null && hpi.getDeleteReason() != null) {
            if (hpi.getDeleteReason().startsWith("REJECTED")) {
                return "REJECTED";
            }
            if (hpi.getDeleteReason().startsWith("CANCELLED")) {
                return "CANCELLED";
            }
        }
        HistoricVariableInstance decisionVar = historyService.createHistoricVariableInstanceQuery()
                .processInstanceId(processInstanceId)
                .variableName("decision")
                .singleResult();
        if (decisionVar != null && "REJECTED".equals(String.valueOf(decisionVar.getValue()))) {
            return "REJECTED";
        }
        return defaultStatus;
    }

    static int toInt(Object val, int fallback) {
        if (val instanceof Number n) {
            return n.intValue();
        }
        return fallback;
    }

    static RuntimeException unwrapBusinessException(RuntimeException ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            if (cursor instanceof IllegalStateException ise) {
                return ise;
            }
            cursor = cursor.getCause();
        }
        return ex;
    }
}
