package hai704i.agence.grpc;

import io.grpc.Context;
import io.grpc.Deadline;
import io.grpc.ForwardingServerCall.SimpleForwardingServerCall;
import io.grpc.ForwardingServerCallListener.SimpleForwardingServerCallListener;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.grpc.server.GlobalServerInterceptor;
import org.springframework.stereotype.Component;

/** Journal des appels reçus du comparateur : méthode, deadline restante, statut final ou annulation. */
@Component
@GlobalServerInterceptor
public class JournalAppels implements ServerInterceptor {

    private static final Logger JOURNAL = LoggerFactory.getLogger(JournalAppels.class);

    @Override
    public <Q, R> ServerCall.Listener<Q> interceptCall(ServerCall<Q, R> appel, Metadata entetes,
                                                       ServerCallHandler<Q, R> suite) {
        String methode = appel.getMethodDescriptor().getFullMethodName();
        Deadline deadline = Context.current().getDeadline();
        JOURNAL.info("-> {} deadline={}", methode,
                deadline == null ? "aucune" : deadline.timeRemaining(TimeUnit.MILLISECONDS) + " ms");
        ServerCall<Q, R> observe = new SimpleForwardingServerCall<>(appel) {
            @Override
            public void close(Status statut, Metadata fin) {
                JOURNAL.info("<- {} {}{}", methode, statut.getCode(),
                        statut.getDescription() == null ? "" : " : " + statut.getDescription());
                super.close(statut, fin);
            }
        };
        return new SimpleForwardingServerCallListener<>(suite.startCall(observe, entetes)) {
            @Override
            public void onCancel() {
                JOURNAL.info("<- {} annulé (deadline dépassée ou comparateur parti)", methode);
                super.onCancel();
            }
        };
    }
}
