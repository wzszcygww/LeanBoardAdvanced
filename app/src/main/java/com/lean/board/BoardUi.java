package com.lean.board;

import android.view.View;

/** 两种棋盘视图的统一接口，供 PlayActivity 调用。 */
public interface BoardUi {

    View view();

    void setLocked(boolean locked);

    void clearSelection();

    /** 播放最近一手的动画；captured 为被吃掉的棋子编码（五子棋传 0）。 */
    void animateMove(int fr, int fc, int tr, int tc, int captured);

    void setPrefs(boolean hints, boolean lastMark, boolean anim);

    void refresh();
}