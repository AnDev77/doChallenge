package com.fitmeet.briefing.generation;

import java.util.List;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** Calls a configured Spring AI provider; an absent model fails closed at invocation. */
@Component
public class SpringAiBriefingModel implements BriefingModel {
    private final ObjectProvider<ChatModel> models;
    private final java.time.Duration timeout;
    private final java.util.concurrent.Semaphore permit=new java.util.concurrent.Semaphore(1);
    private final java.util.concurrent.ExecutorService executor=java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor();

    @org.springframework.beans.factory.annotation.Autowired
    public SpringAiBriefingModel(ObjectProvider<ChatModel> models,org.springframework.core.env.Environment env) {
        this(models,java.time.Duration.ofSeconds(env.getProperty("app.briefing.model-timeout-seconds",Long.class,120L)));
        if(timeout.compareTo(java.time.Duration.ofSeconds(5))<0||timeout.compareTo(java.time.Duration.ofSeconds(240))>0)
            throw new IllegalArgumentException("Model timeout must be 5..240 seconds");
    }
    public SpringAiBriefingModel(ObjectProvider<ChatModel> models){this(models,java.time.Duration.ofSeconds(120));}
    SpringAiBriefingModel(ObjectProvider<ChatModel> models,java.time.Duration timeout){this.models=models;this.timeout=timeout;}

    @Override
    public String complete(String systemInstruction, String evidenceInput) {
        var model = models.getIfAvailable();
        if (model == null) throw new IllegalStateException("Briefing chat model is not configured");
        if(!permit.tryAcquire())throw new IllegalStateException("MODEL_BUSY");
        var task=new java.util.concurrent.FutureTask<>(()->model.call(new Prompt(List.of(new SystemMessage(systemInstruction),new UserMessage(evidenceInput)))));
        try {executor.execute(()->{try {task.run();}finally {permit.release();}});}
        catch(RuntimeException rejected){permit.release();throw new IllegalStateException("MODEL_EXECUTOR_UNAVAILABLE");}
        org.springframework.ai.chat.model.ChatResponse response;
        try {response=task.get(timeout.toMillis(),java.util.concurrent.TimeUnit.MILLISECONDS);}
        catch(java.util.concurrent.TimeoutException error){task.cancel(true);throw new IllegalStateException("MODEL_TIMEOUT");}
        catch(InterruptedException error){task.cancel(true);Thread.currentThread().interrupt();throw new IllegalStateException("MODEL_INTERRUPTED");}
        catch(java.util.concurrent.ExecutionException error){throw new IllegalStateException("MODEL_PROVIDER_FAILURE");}
        if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
            throw new IllegalStateException("Briefing chat model returned no output");
        }
        String text=response.getResult().getOutput().getText();
        if(text==null||text.length()>40000)throw new IllegalStateException("MODEL_OUTPUT_BOUND");return text;
    }
    @jakarta.annotation.PreDestroy public void close(){executor.shutdownNow();}
}
