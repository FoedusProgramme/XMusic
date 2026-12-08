package com.xapps.media.xmusic.ui.scroll;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.TimeInterpolator;
import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewPropertyAnimator;
import android.view.animation.AnimationUtils;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SimpleItemAnimator;

import java.util.ArrayList;
import java.util.List;

public class ExpressiveItemAnimator extends SimpleItemAnimator {

    private static final long ADD_STAGGER_STEP_MS = 18L;
    private static final int ADD_STAGGER_MAX_ITEMS = 8;

    private final TimeInterpolator emphasizedInterpolator;
    private final TimeInterpolator decelerateInterpolator;
    private final TimeInterpolator accelerateInterpolator;
    private final float addRisePx;

    private final ArrayList<RecyclerView.ViewHolder> pendingRemovals = new ArrayList<>();
    private final ArrayList<RecyclerView.ViewHolder> pendingAdditions = new ArrayList<>();
    private final ArrayList<MoveInfo> pendingMoves = new ArrayList<>();
    private final ArrayList<ChangeInfo> pendingChanges = new ArrayList<>();

    private final ArrayList<ArrayList<RecyclerView.ViewHolder>> additionsList = new ArrayList<>();
    private final ArrayList<ArrayList<MoveInfo>> movesList = new ArrayList<>();
    private final ArrayList<ArrayList<ChangeInfo>> changesList = new ArrayList<>();

    private final ArrayList<RecyclerView.ViewHolder> addAnimations = new ArrayList<>();
    private final ArrayList<RecyclerView.ViewHolder> moveAnimations = new ArrayList<>();
    private final ArrayList<RecyclerView.ViewHolder> removeAnimations = new ArrayList<>();
    private final ArrayList<RecyclerView.ViewHolder> changeAnimations = new ArrayList<>();

    private static class MoveInfo {
        final RecyclerView.ViewHolder holder;
        final int fromX, fromY, toX, toY;

        MoveInfo(RecyclerView.ViewHolder holder, int fromX, int fromY, int toX, int toY) {
            this.holder = holder;
            this.fromX = fromX;
            this.fromY = fromY;
            this.toX = toX;
            this.toY = toY;
        }
    }

    private static class ChangeInfo {
        RecyclerView.ViewHolder oldHolder;
        RecyclerView.ViewHolder newHolder;
        final int fromX, fromY, toX, toY;

        ChangeInfo(RecyclerView.ViewHolder oldHolder, RecyclerView.ViewHolder newHolder,
                   int fromX, int fromY, int toX, int toY) {
            this.oldHolder = oldHolder;
            this.newHolder = newHolder;
            this.fromX = fromX;
            this.fromY = fromY;
            this.toX = toX;
            this.toY = toY;
        }
    }

    public ExpressiveItemAnimator(@NonNull Context context) {
        setSupportsChangeAnimations(false);
        setRemoveDuration(200L);
        setMoveDuration(400L);
        setAddDuration(360L);
        setChangeDuration(260L);

        emphasizedInterpolator = resolveInterpolator(
                context,
                com.google.android.material.R.attr.motionEasingEmphasizedInterpolator,
                new PathInterpolator(0.2f, 0f, 0f, 1f)
        );
        decelerateInterpolator = resolveInterpolator(
                context,
                com.google.android.material.R.attr.motionEasingEmphasizedDecelerateInterpolator,
                new PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
        );
        accelerateInterpolator = resolveInterpolator(
                context,
                com.google.android.material.R.attr.motionEasingEmphasizedAccelerateInterpolator,
                new PathInterpolator(0.3f, 0f, 0.8f, 0.15f)
        );

        addRisePx = 16f * context.getResources().getDisplayMetrics().density;
    }

    private static TimeInterpolator resolveInterpolator(@NonNull Context context, int attr, @NonNull TimeInterpolator fallback) {
        TypedValue tv = new TypedValue();
        if (context.getTheme().resolveAttribute(attr, tv, true) && tv.resourceId != 0) {
            try {
                return AnimationUtils.loadInterpolator(context, tv.resourceId);
            } catch (Exception ignored) {
            }
        }
        return fallback;
    }

    @Override
    public void runPendingAnimations() {
        boolean removalsPending = !pendingRemovals.isEmpty();
        boolean movesPending = !pendingMoves.isEmpty();
        boolean changesPending = !pendingChanges.isEmpty();
        boolean additionsPending = !pendingAdditions.isEmpty();

        if (!removalsPending && !movesPending && !changesPending && !additionsPending) {
            return;
        }

        for (RecyclerView.ViewHolder holder : pendingRemovals) {
            animateRemoveImpl(holder);
        }
        pendingRemovals.clear();

        if (movesPending) {
            final ArrayList<MoveInfo> moves = new ArrayList<>(pendingMoves);
            movesList.add(moves);
            pendingMoves.clear();
            Runnable mover = () -> {
                for (MoveInfo moveInfo : moves) {
                    animateMoveImpl(moveInfo.holder, moveInfo.fromX, moveInfo.fromY, moveInfo.toX, moveInfo.toY);
                }
                moves.clear();
                movesList.remove(moves);
            };
            if (removalsPending) {
                View view = moves.get(0).holder.itemView;
                view.postOnAnimationDelayed(mover, Math.max(80L, getRemoveDuration() / 2));
            } else {
                mover.run();
            }
        }

        if (changesPending) {
            final ArrayList<ChangeInfo> changes = new ArrayList<>(pendingChanges);
            changesList.add(changes);
            pendingChanges.clear();
            Runnable changer = () -> {
                for (ChangeInfo change : changes) {
                    animateChangeImpl(change);
                }
                changes.clear();
                changesList.remove(changes);
            };
            if (removalsPending) {
                changes.get(0).oldHolder.itemView.postOnAnimationDelayed(changer, getRemoveDuration());
            } else {
                changer.run();
            }
        }

        if (additionsPending) {
            final ArrayList<RecyclerView.ViewHolder> additions = new ArrayList<>(pendingAdditions);
            additionsList.add(additions);
            pendingAdditions.clear();
            Runnable adder = () -> {
                for (int i = 0; i < additions.size(); i++) {
                    animateAddImpl(additions.get(i), i);
                }
                additions.clear();
                additionsList.remove(additions);
            };
            if (removalsPending || movesPending || changesPending) {
                long removeDelay = removalsPending ? Math.max(90L, getRemoveDuration() - 60L) : 0L;
                long moveDelay = movesPending ? 60L : 0L;
                long changeDelay = changesPending ? getChangeDuration() / 2 : 0L;
                long totalDelay = removeDelay + Math.max(moveDelay, changeDelay);
                additions.get(0).itemView.postOnAnimationDelayed(adder, totalDelay);
            } else {
                adder.run();
            }
        }
    }

    @Override
    public boolean animateRemove(RecyclerView.ViewHolder holder) {
        resetAnimation(holder);
        pendingRemovals.add(holder);
        return true;
    }

    private void animateRemoveImpl(final RecyclerView.ViewHolder holder) {
        final View view = holder.itemView;
        final ViewPropertyAnimator animation = view.animate();
        removeAnimations.add(holder);
        animation.setDuration(getRemoveDuration())
                .setStartDelay(0L)
                .setInterpolator(accelerateInterpolator)
                .alpha(0f)
                .scaleX(0.90f)
                .scaleY(0.90f)
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationStart(Animator animator) {
                        dispatchRemoveStarting(holder);
                    }

                    @Override
                    public void onAnimationCancel(Animator animator) {
                        restoreViewState(view);
                    }

                    @Override
                    public void onAnimationEnd(Animator animator) {
                        animation.setListener(null);
                        restoreViewState(view);
                        dispatchRemoveFinished(holder);
                        removeAnimations.remove(holder);
                        dispatchFinishedWhenDone();
                    }
                })
                .start();
    }

    @Override
    public boolean animateAdd(RecyclerView.ViewHolder holder) {
        resetAnimation(holder);
        View view = holder.itemView;
        view.setAlpha(0f);
        view.setScaleX(0.90f);
        view.setScaleY(0.90f);
        view.setTranslationY(addRisePx);
        pendingAdditions.add(holder);
        return true;
    }

    private void animateAddImpl(final RecyclerView.ViewHolder holder, int index) {
        final View view = holder.itemView;
        final ViewPropertyAnimator animation = view.animate();
        addAnimations.add(holder);
        long staggerDelay = Math.min(index, ADD_STAGGER_MAX_ITEMS) * ADD_STAGGER_STEP_MS;
        animation.alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setStartDelay(staggerDelay)
                .setDuration(getAddDuration())
                .setInterpolator(decelerateInterpolator)
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationStart(Animator animator) {
                        dispatchAddStarting(holder);
                    }

                    @Override
                    public void onAnimationCancel(Animator animator) {
                        restoreViewState(view);
                    }

                    @Override
                    public void onAnimationEnd(Animator animator) {
                        animation.setListener(null);
                        animation.setStartDelay(0L);
                        restoreViewState(view);
                        dispatchAddFinished(holder);
                        addAnimations.remove(holder);
                        dispatchFinishedWhenDone();
                    }
                })
                .start();
    }

    @Override
    public boolean animateMove(RecyclerView.ViewHolder holder, int fromX, int fromY, int toX, int toY) {
        resetAnimation(holder);
        dispatchMoveFinished(holder);
        return false;
    }

    private void animateMoveImpl(final RecyclerView.ViewHolder holder, int fromX, int fromY, int toX, int toY) {
        final View view = holder.itemView;
        final int deltaX = toX - fromX;
        final int deltaY = toY - fromY;
        if (deltaX != 0) {
            view.animate().translationX(0f);
        }
        if (deltaY != 0) {
            view.animate().translationY(0f);
        }
        final ViewPropertyAnimator animation = view.animate();
        moveAnimations.add(holder);
        animation.setDuration(getMoveDuration())
                .setStartDelay(0L)
                .setInterpolator(emphasizedInterpolator)
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationStart(Animator animator) {
                        dispatchMoveStarting(holder);
                    }

                    @Override
                    public void onAnimationCancel(Animator animator) {
                        if (deltaX != 0) view.setTranslationX(0f);
                        if (deltaY != 0) view.setTranslationY(0f);
                    }

                    @Override
                    public void onAnimationEnd(Animator animator) {
                        animation.setListener(null);
                        dispatchMoveFinished(holder);
                        moveAnimations.remove(holder);
                        dispatchFinishedWhenDone();
                    }
                })
                .start();
    }

    @Override
    public boolean animateChange(RecyclerView.ViewHolder oldHolder, RecyclerView.ViewHolder newHolder,
                                 int fromX, int fromY, int toX, int toY) {
        if (oldHolder == newHolder) {
            return animateMove(oldHolder, fromX, fromY, toX, toY);
        }
        final float prevTranslationX = oldHolder.itemView.getTranslationX();
        final float prevTranslationY = oldHolder.itemView.getTranslationY();
        final float prevAlpha = oldHolder.itemView.getAlpha();
        resetAnimation(oldHolder);
        int deltaX = (int) (toX - fromX - prevTranslationX);
        int deltaY = (int) (toY - fromY - prevTranslationY);
        oldHolder.itemView.setTranslationX(prevTranslationX);
        oldHolder.itemView.setTranslationY(prevTranslationY);
        oldHolder.itemView.setAlpha(prevAlpha);
        if (newHolder != null) {
            resetAnimation(newHolder);
            newHolder.itemView.setTranslationX(-deltaX);
            newHolder.itemView.setTranslationY(-deltaY);
            newHolder.itemView.setAlpha(0f);
        }
        pendingChanges.add(new ChangeInfo(oldHolder, newHolder, fromX, fromY, toX, toY));
        return true;
    }

    private void animateChangeImpl(final ChangeInfo changeInfo) {
        final RecyclerView.ViewHolder holder = changeInfo.oldHolder;
        final View view = holder == null ? null : holder.itemView;
        final RecyclerView.ViewHolder newHolder = changeInfo.newHolder;
        final View newView = newHolder != null ? newHolder.itemView : null;

        if (view != null) {
            final ViewPropertyAnimator oldAnim = view.animate().setDuration(getChangeDuration());
            changeAnimations.add(changeInfo.oldHolder);
            oldAnim.translationX(changeInfo.toX - changeInfo.fromX)
                    .translationY(changeInfo.toY - changeInfo.fromY)
                    .alpha(0f)
                    .setInterpolator(emphasizedInterpolator)
                    .setListener(new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationStart(Animator animator) {
                            dispatchChangeStarting(changeInfo.oldHolder, true);
                        }

                        @Override
                        public void onAnimationEnd(Animator animator) {
                            oldAnim.setListener(null);
                            restoreViewState(view);
                            dispatchChangeFinished(changeInfo.oldHolder, true);
                            changeAnimations.remove(changeInfo.oldHolder);
                            dispatchFinishedWhenDone();
                        }
                    })
                    .start();
        }
        if (newView != null) {
            final ViewPropertyAnimator newAnim = newView.animate();
            changeAnimations.add(changeInfo.newHolder);
            newAnim.translationX(0f)
                    .translationY(0f)
                    .alpha(1f)
                    .setDuration(getChangeDuration())
                    .setInterpolator(emphasizedInterpolator)
                    .setListener(new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationStart(Animator animator) {
                            dispatchChangeStarting(changeInfo.newHolder, false);
                        }

                        @Override
                        public void onAnimationEnd(Animator animator) {
                            newAnim.setListener(null);
                            restoreViewState(newView);
                            dispatchChangeFinished(changeInfo.newHolder, false);
                            changeAnimations.remove(changeInfo.newHolder);
                            dispatchFinishedWhenDone();
                        }
                    })
                    .start();
        }
    }

    private void endChangeAnimation(List<ChangeInfo> infoList, RecyclerView.ViewHolder item) {
        for (int i = infoList.size() - 1; i >= 0; i--) {
            ChangeInfo changeInfo = infoList.get(i);
            if (endChangeAnimationIfNecessary(changeInfo, item)) {
                if (changeInfo.oldHolder == null && changeInfo.newHolder == null) {
                    infoList.remove(changeInfo);
                }
            }
        }
    }

    private void endChangeAnimationIfNecessary(ChangeInfo changeInfo) {
        if (changeInfo.oldHolder != null) {
            endChangeAnimationIfNecessary(changeInfo, changeInfo.oldHolder);
        }
        if (changeInfo.newHolder != null) {
            endChangeAnimationIfNecessary(changeInfo, changeInfo.newHolder);
        }
    }

    private boolean endChangeAnimationIfNecessary(ChangeInfo changeInfo, RecyclerView.ViewHolder item) {
        boolean oldItem = false;
        if (changeInfo.newHolder == item) {
            changeInfo.newHolder = null;
        } else if (changeInfo.oldHolder == item) {
            changeInfo.oldHolder = null;
            oldItem = true;
        } else {
            return false;
        }
        restoreViewState(item.itemView);
        dispatchChangeFinished(item, oldItem);
        return true;
    }

    @Override
    public void endAnimation(@NonNull RecyclerView.ViewHolder item) {
        final View view = item.itemView;
        view.animate().cancel();
        for (int i = pendingMoves.size() - 1; i >= 0; i--) {
            MoveInfo moveInfo = pendingMoves.get(i);
            if (moveInfo.holder == item) {
                view.setTranslationY(0f);
                view.setTranslationX(0f);
                dispatchMoveFinished(item);
                pendingMoves.remove(i);
            }
        }
        endChangeAnimation(pendingChanges, item);
        if (pendingRemovals.remove(item)) {
            restoreViewState(view);
            dispatchRemoveFinished(item);
        }
        if (pendingAdditions.remove(item)) {
            restoreViewState(view);
            dispatchAddFinished(item);
        }

        for (int i = changesList.size() - 1; i >= 0; i--) {
            ArrayList<ChangeInfo> changes = changesList.get(i);
            endChangeAnimation(changes, item);
            if (changes.isEmpty()) {
                changesList.remove(i);
            }
        }
        for (int i = movesList.size() - 1; i >= 0; i--) {
            ArrayList<MoveInfo> moves = movesList.get(i);
            for (int j = moves.size() - 1; j >= 0; j--) {
                MoveInfo moveInfo = moves.get(j);
                if (moveInfo.holder == item) {
                    view.setTranslationY(0f);
                    view.setTranslationX(0f);
                    dispatchMoveFinished(item);
                    moves.remove(j);
                    if (moves.isEmpty()) {
                        movesList.remove(i);
                    }
                    break;
                }
            }
        }
        for (int i = additionsList.size() - 1; i >= 0; i--) {
            ArrayList<RecyclerView.ViewHolder> additions = additionsList.get(i);
            if (additions.remove(item)) {
                restoreViewState(view);
                dispatchAddFinished(item);
                if (additions.isEmpty()) {
                    additionsList.remove(i);
                }
            }
        }

        removeAnimations.remove(item);
        addAnimations.remove(item);
        changeAnimations.remove(item);
        moveAnimations.remove(item);
        dispatchFinishedWhenDone();
    }

    private void resetAnimation(RecyclerView.ViewHolder holder) {
        holder.itemView.animate().cancel();
        endAnimation(holder);
    }

    private void restoreViewState(View view) {
        view.setAlpha(1f);
        view.setScaleX(1f);
        view.setScaleY(1f);
        view.setTranslationX(0f);
        view.setTranslationY(0f);
    }

    @Override
    public boolean isRunning() {
        return (!pendingAdditions.isEmpty()
                || !pendingChanges.isEmpty()
                || !pendingMoves.isEmpty()
                || !pendingRemovals.isEmpty()
                || !moveAnimations.isEmpty()
                || !removeAnimations.isEmpty()
                || !addAnimations.isEmpty()
                || !changeAnimations.isEmpty()
                || !movesList.isEmpty()
                || !additionsList.isEmpty()
                || !changesList.isEmpty());
    }

    private void dispatchFinishedWhenDone() {
        if (!isRunning()) {
            dispatchAnimationsFinished();
        }
    }

    @Override
    public void endAnimations() {
        for (int i = pendingMoves.size() - 1; i >= 0; i--) {
            MoveInfo item = pendingMoves.get(i);
            item.holder.itemView.setTranslationY(0f);
            item.holder.itemView.setTranslationX(0f);
            dispatchMoveFinished(item.holder);
            pendingMoves.remove(i);
        }
        for (int i = pendingRemovals.size() - 1; i >= 0; i--) {
            RecyclerView.ViewHolder item = pendingRemovals.get(i);
            restoreViewState(item.itemView);
            dispatchRemoveFinished(item);
            pendingRemovals.remove(i);
        }
        for (int i = pendingAdditions.size() - 1; i >= 0; i--) {
            RecyclerView.ViewHolder item = pendingAdditions.get(i);
            restoreViewState(item.itemView);
            dispatchAddFinished(item);
            pendingAdditions.remove(i);
        }
        for (int i = pendingChanges.size() - 1; i >= 0; i--) {
            endChangeAnimationIfNecessary(pendingChanges.get(i));
        }
        pendingChanges.clear();

        if (!isRunning()) {
            return;
        }

        for (int i = movesList.size() - 1; i >= 0; i--) {
            ArrayList<MoveInfo> moves = movesList.get(i);
            for (int j = moves.size() - 1; j >= 0; j--) {
                MoveInfo moveInfo = moves.get(j);
                moveInfo.holder.itemView.setTranslationY(0f);
                moveInfo.holder.itemView.setTranslationX(0f);
                dispatchMoveFinished(moveInfo.holder);
                moves.remove(j);
                if (moves.isEmpty()) {
                    movesList.remove(moves);
                }
            }
        }
        for (int i = additionsList.size() - 1; i >= 0; i--) {
            ArrayList<RecyclerView.ViewHolder> additions = additionsList.get(i);
            for (int j = additions.size() - 1; j >= 0; j--) {
                RecyclerView.ViewHolder item = additions.get(j);
                restoreViewState(item.itemView);
                dispatchAddFinished(item);
                additions.remove(j);
                if (additions.isEmpty()) {
                    additionsList.remove(additions);
                }
            }
        }
        for (int i = changesList.size() - 1; i >= 0; i--) {
            ArrayList<ChangeInfo> changes = changesList.get(i);
            for (int j = changes.size() - 1; j >= 0; j--) {
                endChangeAnimationIfNecessary(changes.get(j));
                if (changes.isEmpty()) {
                    changesList.remove(changes);
                }
            }
        }

        cancelAll(removeAnimations);
        cancelAll(moveAnimations);
        cancelAll(addAnimations);
        cancelAll(changeAnimations);
        dispatchAnimationsFinished();
    }

    private void cancelAll(List<RecyclerView.ViewHolder> viewHolders) {
        for (int i = viewHolders.size() - 1; i >= 0; i--) {
            viewHolders.get(i).itemView.animate().cancel();
        }
    }

    @Override
    public boolean canReuseUpdatedViewHolder(@NonNull RecyclerView.ViewHolder viewHolder, @NonNull List<Object> payloads) {
        return !payloads.isEmpty() || super.canReuseUpdatedViewHolder(viewHolder, payloads);
    }
}
