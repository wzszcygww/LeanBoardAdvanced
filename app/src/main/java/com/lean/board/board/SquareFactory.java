package com.lean.board.board;

public final class SquareFactory {
    private SquareFactory() {
    }

    public static SquareGame create(String key) {
        return create(key, 0, 0);
    }

    public static SquareGame create(String key, int size, int rule) {
        SquareGame g;
        switch (key == null ? "" : key) {
            case "chess":
                g = new ChessGame();
                break;
            case "jungle":
                g = new JungleGame();
                break;
            case "checkers":
                g = new CheckersGame();
                break;
            case "junqi":
                g = new JunqiGame();
                break;
            case "go":
            default:
                g = new GoGame(size == 1 ? 13 : size == 2 ? 19 : 9);
                break;
        }
        g.setRule(rule);
        return g;
    }

    public static String title(android.content.Context c, String key) {
        int id;
        switch (key == null ? "" : key) {
            case "chess": id = com.lean.board.R.string.sq_chess; break;
            case "jungle": id = com.lean.board.R.string.sq_jungle; break;
            case "checkers": id = com.lean.board.R.string.sq_checkers; break;
            case "junqi": id = com.lean.board.R.string.sq_junqi; break;
            case "go":
            default: id = com.lean.board.R.string.sq_go; break;
        }
        return c.getString(id);
    }
}
