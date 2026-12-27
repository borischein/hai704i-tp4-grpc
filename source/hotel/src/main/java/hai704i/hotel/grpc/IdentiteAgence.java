package hai704i.hotel.grpc;

import io.grpc.Context;
import io.grpc.Contexts;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import org.springframework.grpc.server.GlobalServerInterceptor;
import org.springframework.stereotype.Component;

/**
 * Intercepteur serveur : copie l'identité de l'agence (métadonnées x-agence-id, x-agence-secret)
 * dans le Context de l'appel, seul moyen pour le service de lire des en-têtes en grpc-java.
 *
 * <p>Il ne VÉRIFIE rien : la vérification reste dans le service (ServiceHotelGrpc.agence()).
 */
@Component
@GlobalServerInterceptor
public class IdentiteAgence implements ServerInterceptor {

    public static final Metadata.Key<String> EN_TETE_ID =
            Metadata.Key.of("x-agence-id", Metadata.ASCII_STRING_MARSHALLER);
    public static final Metadata.Key<String> EN_TETE_SECRET =
            Metadata.Key.of("x-agence-secret", Metadata.ASCII_STRING_MARSHALLER);

    static final Context.Key<String> ID = Context.key("x-agence-id");
    static final Context.Key<String> SECRET = Context.key("x-agence-secret");

    @Override
    public <Q, R> ServerCall.Listener<Q> interceptCall(ServerCall<Q, R> appel, Metadata entetes,
                                                       ServerCallHandler<Q, R> suite) {
        Context contexte = Context.current()
                .withValue(ID, entetes.get(EN_TETE_ID))
                .withValue(SECRET, entetes.get(EN_TETE_SECRET));
        return Contexts.interceptCall(contexte, appel, entetes, suite);
    }
}
