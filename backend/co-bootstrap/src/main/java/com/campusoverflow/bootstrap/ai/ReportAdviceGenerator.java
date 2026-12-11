package com.campusoverflow.bootstrap.ai;

import com.campusoverflow.qa.api.event.ReportCreatedEvent;
import com.campusoverflow.qa.application.command.AiAdviceCommand;
import java.util.Optional;

/** 举报 AI 建议生成端口：实现可以是本地规则，也可以是真实大模型；失败返回空。 */
public interface ReportAdviceGenerator {

    /** 生成只读建议；不应抛异常，异常由调用方兜底。 */
    Optional<AiAdviceCommand> generate(ReportCreatedEvent event);
}
