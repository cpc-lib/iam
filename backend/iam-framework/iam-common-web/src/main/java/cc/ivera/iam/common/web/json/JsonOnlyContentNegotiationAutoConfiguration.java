package cc.ivera.iam.common.web.json;

import java.util.List;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * SPEC §1.6：平台对外 HTTP 响应契约固定为 JSON（统一响应封装），禁止内容协商降级为 XML。
 *
 * <p>分库分表中间件在运行期引入了 {@code jackson-dataformat-xml}，Spring MVC 会因此注册 XML 消息转换器，
 * 且其优先级高于 Jackson JSON 转换器，导致 {@code Accept: * / *} 的客户端被静默降级为 XML 响应。
 * 此处显式移除 XML 转换器，保证既有 JSON 契约不因数据层依赖变化而漂移。</p>
 */
@AutoConfiguration
@ConditionalOnClass(WebMvcConfigurer.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class JsonOnlyContentNegotiationAutoConfiguration implements WebMvcConfigurer {

    private static final String JACKSON_XML_CONVERTER =
            "org.springframework.http.converter.xml.MappingJackson2XmlHttpMessageConverter";

    @Override
    public void extendMessageConverters(List<HttpMessageConverter<?>> converters) {
        converters.removeIf(converter -> JACKSON_XML_CONVERTER.equals(converter.getClass().getName()));
    }
}
