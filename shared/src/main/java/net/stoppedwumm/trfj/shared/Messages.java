package net.stoppedwumm.trfj.shared;
// All messages are bidirectional
// Messages that ask for Information or request an action from the server.
public class Messages {
    public enum Questions {
        HI,
        CAPABILITIES,
        PING,
        REGISTER,
        SHUTDOWN,
        PASSWORD_PLEASE,
        PASSWORD,
        WHAT_IS_YOUR_ID,
    }

    public enum Misc {
        ERROR,
        DISCONNECT
    }

    public enum Responses {
        GDAY, // response to HI
        WATCH_THIS, // response to CAPABILITIES
        PONG, // response to PING
        ON_THE_LIST, // response to REGISTER
        BYE, // response to SHUTDOWN
        PASSWORD_ACCEPTED, // response to PASSWORD
        PASSWORD_REJECTED, // response to PASSWORD
        ACTION_NOT_ALLOWED, // response to any action that is not allowed, such as sending a message when the client is not registered
        ASSIGNED_ID, // response at any point when the server decides to reassign the client's ID.
        ON_HOLD, // this puts the socket object in the server into the low priority stack. If an message gets send, it gets moved back to the high priority stack. This is useful for when a client is not doing anything and the server wants to free up resources for other clients. The client can be moved back to the high priority stack by sending a message to the server.
        BUSY, // this is sent when the server is too busy to handle the request. The client should try again later.
        MY_ID, // response to WHAT_IS_YOUR_ID
        IM_NEW, // response to WHAT_IS_YOUR_ID when the server has not assigned an ID yet.
    }
}