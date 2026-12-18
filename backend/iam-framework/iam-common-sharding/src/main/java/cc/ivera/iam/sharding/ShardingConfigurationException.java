package cc.ivera.iam.sharding;

/**
 * 分片配置或路由不满足 Fail-Closed 红线时抛出，进程必须在启动期或请求期直接失败，禁止回退放行。
 */
public class ShardingConfigurationException extends IllegalStateException {

    private static final long serialVersionUID = 1L;

    public ShardingConfigurationException(String message) {
        super(message);
    }

    public ShardingConfigurationException(String message, Throwable cause) {
        super(message, cause);
    }
}
