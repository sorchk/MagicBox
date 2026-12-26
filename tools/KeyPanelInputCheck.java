package com.magicbox.webview;

public final class KeyPanelInputCheck {
    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    public static void main(String[] args) {
        check(KeyPanelInput.singlePrintableAsciiCode("a") == 'a', "letter a");
        check(KeyPanelInput.singlePrintableAsciiCode("a") == 97, "letter a code");
        check(KeyPanelInput.singlePrintableAsciiCode(" ") == ' ', "space");
        check(KeyPanelInput.singlePrintableAsciiCode("!") == '!', "bang boundary");
        check(KeyPanelInput.singlePrintableAsciiCode("~") == '~', "tilde boundary");
        check(KeyPanelInput.singlePrintableAsciiCode("0") == '0', "digit");
        check(KeyPanelInput.singlePrintableAsciiCode("A") == 'A', "uppercase");

        check(KeyPanelInput.singlePrintableAsciiCode(null) == -1, "null");
        check(KeyPanelInput.singlePrintableAsciiCode("") == -1, "empty");
        check(KeyPanelInput.singlePrintableAsciiCode("ab") == -1, "two chars");
        check(KeyPanelInput.singlePrintableAsciiCode("你") == -1, "chinese");
        check(KeyPanelInput.singlePrintableAsciiCode("😀") == -1, "emoji");
        check(KeyPanelInput.singlePrintableAsciiCode("\n") == -1, "newline");
        check(KeyPanelInput.singlePrintableAsciiCode("\r") == -1, "carriage return");
        check(KeyPanelInput.singlePrintableAsciiCode("\t") == -1, "tab");
        check(KeyPanelInput.singlePrintableAsciiCode("a\n") == -1, "multiline text");
        check(KeyPanelInput.singlePrintableAsciiCode("\u001f") == -1, "unit separator");
        check(KeyPanelInput.singlePrintableAsciiCode("\u007f") == -1, "delete control");

        check(KeyPanelInput.deleteActionFor(1, 0) == KeyPanelInput.DELETE_BACKSPACE,
                "single backspace");
        check(KeyPanelInput.deleteActionFor(0, 1) == KeyPanelInput.DELETE_FORWARD,
                "single forward delete");
        check(KeyPanelInput.deleteActionFor(1, 1) == KeyPanelInput.DELETE_NONE,
                "replacement is not a delete");
        check(KeyPanelInput.deleteActionFor(2, 0) == KeyPanelInput.DELETE_NONE,
                "two chars backspace");
        check(KeyPanelInput.deleteActionFor(0, 2) == KeyPanelInput.DELETE_NONE,
                "two chars forward delete");
        check(KeyPanelInput.deleteActionFor(0, 0) == KeyPanelInput.DELETE_NONE,
                "no change");
        check(KeyPanelInput.deleteActionFor(-1, 0) == KeyPanelInput.DELETE_NONE,
                "negative before");
        check(KeyPanelInput.deleteActionFor(0, -1) == KeyPanelInput.DELETE_NONE,
                "negative after");
        check(KeyPanelInput.deleteActionFor(-1, -1) == KeyPanelInput.DELETE_NONE,
                "both negative");
        System.out.println("KeyPanelInputCheck passed");
    }
}
