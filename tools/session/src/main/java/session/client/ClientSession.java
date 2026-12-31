package session.client;

/**
 * A session's part in the clients, for values that only they have. {@code session.json} names the class under
 * {@code "client"}; it needs a constructor without arguments.
 */
public interface ClientSession {
    void values(ClientValues v);
}
