package com.parkpulse.integration.dns;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.cloudsoft.winrm4j.client.ShellCommand;
import io.cloudsoft.winrm4j.client.WinRmClient;
import java.io.Writer;
import org.junit.jupiter.api.Test;

class TrustAllAsyncHttpConduitFactoryTest {

    @Test
    void executeWithClientClosesShellAndReturnsOutput() {
        WinRmClient client = mock(WinRmClient.class);
        ShellCommand shell = mock(ShellCommand.class);
        when(client.createShell()).thenReturn(shell);
        when(shell.execute(anyString(), any(Writer.class), any(Writer.class))).thenAnswer(invocation -> {
            Writer out = invocation.getArgument(1);
            Writer err = invocation.getArgument(2);
            out.write("ok-output");
            err.write("warn-output");
            return 0;
        });

        WinRmDnsManagerClient.WinRmCommandResult result =
                TrustAllAsyncHttpConduitFactory.executeWithClient(client, "Get-DnsServerZone");

        assertThat(result.statusCode()).isZero();
        assertThat(result.stdOut()).isEqualTo("ok-output");
        assertThat(result.stdErr()).isEqualTo("warn-output");
        verify(client).createShell();
        verify(shell).execute(anyString(), any(Writer.class), any(Writer.class));
        verify(shell).close();
    }

    @Test
    void executeWithClientClosesShellEvenWhenExecuteThrows() {
        WinRmClient client = mock(WinRmClient.class);
        ShellCommand shell = mock(ShellCommand.class);
        when(client.createShell()).thenReturn(shell);
        when(shell.execute(anyString(), any(Writer.class), any(Writer.class)))
                .thenThrow(new IllegalStateException("remote fault"));

        assertThatThrownBy(() -> TrustAllAsyncHttpConduitFactory.executeWithClient(client, "Get-DnsServerZone"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("remote fault");

        verify(client).createShell();
        verify(shell).close();
    }
}
