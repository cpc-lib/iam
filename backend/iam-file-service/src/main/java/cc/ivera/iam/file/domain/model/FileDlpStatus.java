package cc.ivera.iam.file.domain.model;

public enum FileDlpStatus {
    PASS,
    MASKED,
    BLOCKED,
    /** DEF-175：无任何字节/样本证据时的诚实结果，禁止以 PASS 冒充已扫描。 */
    NOT_SCANNED
}
