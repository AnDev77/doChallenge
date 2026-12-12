package com.fitmeet.briefing.generation;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.Duration;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;

class ModelDeadlineTest {
    @SuppressWarnings("unchecked") private ObjectProvider<ChatModel> provider(ChatModel model){var provider=(ObjectProvider<ChatModel>)mock(ObjectProvider.class);when(provider.getIfAvailable()).thenReturn(model);return provider;}
    @Test void aSlowProviderTimesOutAndDoesNotStartAnotherPaidCallWhileStillRunning() throws Exception {
        var model=mock(ChatModel.class);var released=new CountDownLatch(1);var entered=new CountDownLatch(1);
        when(model.call(any(org.springframework.ai.chat.prompt.Prompt.class))).thenAnswer(call->{entered.countDown();
            while(released.getCount()>0){try {released.await();}catch(InterruptedException ignored){/* emulate a provider ignoring cancellation */}}
            return null;
        });
        var adapter=new SpringAiBriefingModel(provider(model),Duration.ofMillis(80));
        try {
            assertThatThrownBy(()->adapter.complete("system","fixture")).hasMessage("MODEL_TIMEOUT");assertThat(entered.await(1,TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(()->adapter.complete("system","fixture")).hasMessage("MODEL_BUSY");verify(model,times(1)).call(any(org.springframework.ai.chat.prompt.Prompt.class));
        }finally {released.countDown();adapter.close();}
    }
    @Test void providerBodiesAndCredentialsAreNotIncludedInTheRaisedFailure(){
        var model=mock(ChatModel.class);when(model.call(any(org.springframework.ai.chat.prompt.Prompt.class))).thenThrow(new IllegalStateException("sensitive-provider-body"));
        var adapter=new SpringAiBriefingModel(provider(model),Duration.ofSeconds(2));
        try {assertThatThrownBy(()->adapter.complete("system","fixture")).hasMessage("MODEL_PROVIDER_FAILURE").hasNoCause();}finally{adapter.close();}
    }
}
