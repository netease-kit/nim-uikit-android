// Copyright (c) 2022 NetEase, Inc. All rights reserved.
// Use of this source code is governed by a MIT license that can be
// found in the LICENSE file.

package com.netease.yunxin.kit.chatkit.ui.view.message;

import static com.netease.yunxin.kit.chatkit.ui.view.input.ActionConstants.PAYLOAD_SELECT_STATUS;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.netease.nimlib.sdk.uinfo.model.UserInfo;
import com.netease.nimlib.sdk.v2.message.V2NIMMessage;
import com.netease.nimlib.sdk.v2.message.V2NIMMessagePin;
import com.netease.nimlib.sdk.v2.message.V2NIMMessageRefer;
import com.netease.nimlib.sdk.v2.team.model.V2NIMTeam;
import com.netease.yunxin.kit.chatkit.model.IMMessageInfo;
import com.netease.yunxin.kit.chatkit.ui.ChatUIConfig;
import com.netease.yunxin.kit.chatkit.ui.IChatFactory;
import com.netease.yunxin.kit.chatkit.ui.factory.ChatPopActionFactory;
import com.netease.yunxin.kit.chatkit.ui.interfaces.IMessageData;
import com.netease.yunxin.kit.chatkit.ui.interfaces.IMessageItemClickListener;
import com.netease.yunxin.kit.chatkit.ui.interfaces.IMessageLoadHandler;
import com.netease.yunxin.kit.chatkit.ui.interfaces.IMessageReader;
import com.netease.yunxin.kit.chatkit.ui.model.ChatMessageBean;
import com.netease.yunxin.kit.chatkit.ui.view.message.adapter.ChatMessageAdapter;
import com.netease.yunxin.kit.chatkit.ui.view.popmenu.IChatPopMenu;
import com.netease.yunxin.kit.chatkit.ui.view.popmenu.IChatPopMenuClickListener;
import com.netease.yunxin.kit.common.utils.BarUtils;
import com.netease.yunxin.kit.corekit.im2.model.IMMessageProgress;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** recycler view for show message */
public class ChatMessageListView extends RecyclerView implements IMessageData {

  private final String TAG = "ChatMessageListView";
  private IMessageItemClickListener itemClickListener;

  private ChatMessageAdapter messageAdapter;

  private IMessageLoadHandler loadHandler;

  private IMessageReader messageReader;

  private List<OnListViewEventListener> onListViewEventListeners = new ArrayList<>();
  private GestureDetector gestureDetector;
  private boolean isScroll = false;

  private boolean hasMoreForwardMessages;

  private boolean hasMoreNewerMessages;
  // 加载去重：同一锚点在短时间内只请求一次（实测一次滑动会连发 3 次同一页请求）
  private static final long LOAD_MORE_MIN_INTERVAL_MS = 800;
  private long lastLoadMoreForwardAt;
  private String lastLoadMoreForwardAnchorId;
  private long lastLoadMoreBackgroundAt;
  private String lastLoadMoreBackgroundAnchorId;

  /** Whether a size change should keep the list following the bottom. */
  private boolean followBottomOnSizeChanged;

  // 防抖滚动任务：多条消息快速到来时只执行最后一次滚底
  /** 滚动结束通知：延迟任务统一走这里，视图销毁后不再回调（避免 Fragment detach 后读取资源崩溃） */
  private final Runnable notifyScrollEndRunnable =
      () -> {
        if (getContext() == null || !isAttachedToWindow() || onListViewEventListeners.isEmpty()) {
          return;
        }
        for (OnListViewEventListener listener : onListViewEventListeners) {
          listener.onListViewScrollEnd();
        }
      };

  private final Runnable scrollToEndRunnable =
      () -> {
        if (messageAdapter != null) {
          int count = messageAdapter.getItemCount();
          if (count > 0) {
            scrollToPosition(count - 1);
          }
        }
      };

  private LinearLayoutManager layoutManager;

  public ChatMessageListView(@NonNull Context context) {
    super(context);
    initView(null);
  }

  public ChatMessageListView(@NonNull Context context, @Nullable AttributeSet attrs) {
    super(context, attrs);
    initView(attrs);
  }

  public ChatMessageListView(
      @NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
    super(context, attrs, defStyleAttr);
    initView(attrs);
  }

  private void initView(AttributeSet attrs) {
    setFocusableInTouchMode(false);
    setFocusable(true);
    setClickable(true);
    initRecyclerView();
    gestureDetector =
        new GestureDetector(
            getContext(),
            new GestureDetector.SimpleOnGestureListener() {
              @Override
              public boolean onSingleTapUp(MotionEvent e) {
                if (!isScroll) {
                  if (!onListViewEventListeners.isEmpty()) {
                    for (OnListViewEventListener listener : onListViewEventListeners) {
                      listener.onListViewStartScroll();
                    }
                  }
                  isScroll = true;
                }
                return true;
              }

              @Override
              public boolean onScroll(
                  MotionEvent e1, MotionEvent e2, float distanceX, float distanceY) {
                if (!isScroll) {
                  if (!onListViewEventListeners.isEmpty()) {
                    for (OnListViewEventListener listener : onListViewEventListeners) {
                      listener.onListViewStartScroll();
                    }
                  }
                  isScroll = true;
                }
                return true;
              }
            });
  }

  private void initRecyclerView() {
    layoutManager = new LinearLayoutManager(getContext());
    layoutManager.setStackFromEnd(true);
    setLayoutManager(layoutManager);
    setItemAnimator(null);
    messageAdapter = new ChatMessageAdapter();
    setAdapter(messageAdapter);
  }

  @Override
  public void scrollToPosition(int position) {
    super.scrollToPosition(position);
    this.postDelayed(notifyScrollEndRunnable, 100);
  }

  //设置列表RecyclerView的数据加载停靠位置
  public void setStackFromEnd(boolean stackFromEnd) {
    if (layoutManager != null) {
      layoutManager.setStackFromEnd(stackFromEnd);
    }
  }

  /**
   * should set before add data
   *
   * @param viewHolderFactory your factory
   */
  public void setViewHolderFactory(IChatFactory viewHolderFactory) {
    if (viewHolderFactory == null) {
      return;
    }
    if (messageAdapter != null) {
      messageAdapter.setViewHolderFactory(viewHolderFactory);
    }
  }

  public void addOnListViewEventListener(OnListViewEventListener onListViewEventListener) {
    if (onListViewEventListener != null) {
      onListViewEventListeners.add(onListViewEventListener);
    }
  }

  public void removeOnListViewEventListener(OnListViewEventListener onListViewEventListener) {
    if (onListViewEventListener != null) {
      onListViewEventListeners.remove(onListViewEventListener);
    }
  }

  public IMessageItemClickListener getItemClickListener() {
    return itemClickListener;
  }

  public void setItemClickListener(IMessageItemClickListener itemClickListener) {
    this.itemClickListener = itemClickListener;
    if (messageAdapter != null) {
      messageAdapter.setItemClickListener(itemClickListener);
    }
  }

  public void setPopActionListener(IChatPopMenuClickListener listener) {
    ChatPopActionFactory.getInstance().setActionListener(listener);
  }

  public void setChatPopMenu(IChatPopMenu popAction) {
    ChatPopActionFactory.getInstance().setChatPopMenu(popAction);
  }

  public void setMessageReader(IMessageReader messageReader) {
    this.messageReader = messageReader;
    if (messageAdapter != null) {
      messageAdapter.setMessageReader(messageReader);
    }
  }

  public ChatMessageAdapter getMessageAdapter() {
    return messageAdapter;
  }

  @Override
  public void clearMessageList() {
    messageAdapter.clearMessageList();
    hasMoreNewerMessages = false;
    hasMoreForwardMessages = false;
  }

  @Override
  public void addMessageListForward(List<ChatMessageBean> messageList) {
    if (messageAdapter != null) {
      messageAdapter.forwardMessages(messageList);
    }
  }

  public void setMessageProperties(MessageProperties messageProperties) {
    if (messageAdapter != null) {
      messageAdapter.setMessageProperties(messageProperties);
    }
  }

  public void setChatUIConfig(ChatUIConfig config) {
    if (messageAdapter != null) {
      messageAdapter.setChatUIConfig(config);
    }
  }

  @Override
  public void appendMessageList(List<ChatMessageBean> messageList) {
    if (isLastItemVisible() || messageAdapter.getItemCount() == 0) {
      appendMessageList(messageList, true);
    } else {
      appendMessageList(messageList, false);
    }
  }

  @Override
  public void appendMessageList(List<ChatMessageBean> messageList, boolean needToScrollEnd) {
    followBottomOnSizeChanged = needToScrollEnd;
    if (messageAdapter != null) {
      messageAdapter.appendMessages(messageList);
      if (needToScrollEnd) {
        scrollToEnd();
      }
    }
  }

  @Override
  public void appendMessage(ChatMessageBean message) {
    followBottomOnSizeChanged = true;
    if (messageAdapter != null) {
      messageAdapter.appendMessage(message);
      scrollToEnd();
    }
  }

  @Override
  public void updateMessageStatus(ChatMessageBean message) {
    if (messageAdapter != null) {
      int index = messageAdapter.updateMessageStatus(message);
      if (index < 0 && needScrollToBottom()) {
        scrollToEnd();
      }
    }
  }

  @Override
  public void updateMessage(ChatMessageBean message, Object payload) {
    if (messageAdapter != null) {
      messageAdapter.updateMessage(message, payload);
    }
  }

  @Override
  public void updateMessage(V2NIMMessage message, Object payload) {
    if (messageAdapter != null && message != null) {
      String uuid = message.getMessageClientId();
      ChatMessageBean messageBean = messageAdapter.searchMessage(uuid);
      if (messageBean != null) {
        messageBean.setMessageData(new IMMessageInfo(message));
        messageAdapter.updateMessage(messageBean, payload);
      }
    }
  }

  @Override
  public void updateMessage(String msgClientId, Object payload) {
    if (messageAdapter != null && !TextUtils.isEmpty(msgClientId)) {
      ChatMessageBean messageBean = messageAdapter.searchMessage(msgClientId);
      if (messageBean != null) {
        messageAdapter.updateMessage(messageBean, payload);
      }
    }
  }

  public void updateUserInfo(List<UserInfo> userInfoList) {
    if (messageAdapter != null) {
      messageAdapter.updateUserInfo(userInfoList);
    }
  }

  public void notifyUserInfoChanged(List<String> userInfoList) {
    if (messageAdapter != null) {
      messageAdapter.notifyUserInfoChange(userInfoList);
    }
  }

  @Override
  public void revokeMessage(V2NIMMessageRefer message) {
    if (messageAdapter != null) {
      messageAdapter.revokeMessage(message);
    }
  }

  /**
   * 插入消息
   *
   * @param message 消息
   */
  public void insertMessage(ChatMessageBean message) {
    insertMessage(message, true);
  }

  public void insertMessage(ChatMessageBean message, boolean scroll) {
    followBottomOnSizeChanged = scroll;
    if (messageAdapter != null) {
      int messageIndex = messageAdapter.searchMessagePosition(message.getMsgClientId());
      // 失败重发，如果想要让重发消息展示在最下方，需要再这里remove，然后insertMessageSortByTime
      if (messageIndex >= 0) {
        messageAdapter.updateMessage(message, null);
        return;
      }
      int index = messageAdapter.insertMessageSortByTime(message);
      if (index == -1 && scroll) {
        scrollToEnd();
      }
    }
  }

  /**
   * 根据ClientID移除消息
   *
   * @param clientId 本地ID
   */
  public void removeMessageByClientId(String clientId) {
    if (messageAdapter != null) {
      messageAdapter.removeMessageByClientId(clientId);
    }
  }

  @Override
  public void addPinMessage(String uuid, V2NIMMessagePin pinOption) {
    if (messageAdapter != null) {
      messageAdapter.pinMsg(uuid, pinOption);
    }
  }

  public void updateMessagePin(Map<String, V2NIMMessagePin> pinOptionMap) {
    if (messageAdapter != null) {
      messageAdapter.updateMessagePin(pinOptionMap);
    }
  }

  @Override
  public void removePinMessage(String uuid) {
    if (messageAdapter != null) {
      messageAdapter.removeMessagePin(uuid);
    }
  }

  @Override
  public void deleteMessage(ChatMessageBean message) {
    if (messageAdapter != null) {
      messageAdapter.removeMessage(message);
    }
  }

  @Override
  public void deleteMessage(List<ChatMessageBean> message) {
    if (messageAdapter != null && message != null && !message.isEmpty()) {
      for (ChatMessageBean msg : message) {
        messageAdapter.removeMessage(msg);
      }
    }
  }

  /**
   * 根据clientId删除消息
   *
   * @param clientIds 消息clientId
   */
  public void deleteMessages(List<String> clientIds) {
    if (messageAdapter != null && clientIds != null && !clientIds.isEmpty()) {
      for (String clientId : clientIds) {
        messageAdapter.removeMessageByClientId(clientId);
        messageAdapter.clearReply(clientId);
      }
    }
  }

  public void updateTeamInfo(V2NIMTeam teamInfo) {
    if (messageAdapter != null) {
      messageAdapter.setTeamInfo(teamInfo);
    }
  }

  public void setP2PReceipt(long receipt) {
    messageAdapter.setReceiptTime(receipt);
  }

  public void updateAttachmentProgress(IMMessageProgress progress) {
    messageAdapter.updateMessageProgress(progress);
  }

  public void setLoadHandler(IMessageLoadHandler loadHandler) {
    this.loadHandler = loadHandler;
  }

  public void scrollToEnd() {
    followBottomOnSizeChanged = true;
    if (messageAdapter != null && messageAdapter.getItemCount() > 0) {
      // 先移除已排队的旧任务，再 post 新任务，保证多条消息快速到来时只滚到最终底部
      removeCallbacks(scrollToEndRunnable);
      post(scrollToEndRunnable);
    }
  }

  public ChatMessageBean searchMessage(String messageId) {
    if (messageAdapter != null) {
      return messageAdapter.searchMessage(messageId);
    }
    return null;
  }

  public int searchMessagePosition(String messageId) {
    if (messageAdapter != null) {
      return messageAdapter.searchMessagePosition(messageId);
    }
    return -1;
  }

  public int searchMessagePositionByTime(long messageCreateTime) {
    if (messageAdapter != null) {
      return messageAdapter.searchMessagePositionByTime(messageCreateTime);
    }
    return -1;
  }

  public boolean isMessageVisible(String messageId) {
    int position = searchMessagePosition(messageId);
    return position >= 0
        && layoutManager != null
        && position >= layoutManager.findFirstVisibleItemPosition()
        && position <= layoutManager.findLastVisibleItemPosition();
  }

  @SuppressLint("ClickableViewAccessibility")
  @Override
  public boolean onTouchEvent(MotionEvent e) {
    gestureDetector.onTouchEvent(e);

    if (e.getAction() == MotionEvent.ACTION_CANCEL || e.getAction() == MotionEvent.ACTION_UP) {
      isScroll = false;
    }
    if (!onListViewEventListeners.isEmpty()) {
      for (OnListViewEventListener listener : onListViewEventListeners) {
        listener.onListViewTouched();
      }
    }
    return super.onTouchEvent(e);
  }

  @Override
  protected void onSizeChanged(int w, int h, int oldw, int oldh) {
    if (Math.abs(oldh - h)
        > BarUtils.getStatusBarHeight(getContext()) + BarUtils.getNavBarHeight(getContext())) {
      if (followBottomOnSizeChanged) {
        scrollToEnd();
        this.postDelayed(notifyScrollEndRunnable, 100);
      } else if (hasMoreNewerMessages) {
        scrollBy(0, oldh - h);
      }
    }
    super.onSizeChanged(w, h, oldw, oldh);
  }

  @Override
  protected void onDetachedFromWindow() {
    removeCallbacks(notifyScrollEndRunnable);
    removeCallbacks(scrollToEndRunnable);
    super.onDetachedFromWindow();
  }

  @Override
  public void onScrollStateChanged(int state) {
    super.onScrollStateChanged(state);
    if (state == RecyclerView.SCROLL_STATE_IDLE) {
      followBottomOnSizeChanged = isLastItemVisible();
      if (loadHandler != null && getLayoutManager() != null) {
        LinearLayoutManager layoutManager = (LinearLayoutManager) getLayoutManager();
        int firstPosition = layoutManager.findFirstCompletelyVisibleItemPosition();
        if (firstPosition <= 0 && hasMoreForwardMessages) {
          if (!isLoadMoreThrottled(true)) {
            loadHandler.loadMoreForward(messageAdapter.getFirstMessage());
          }
        } else if (isLastItemVisibleCompleted() && hasMoreNewerMessages) {
          if (!isLoadMoreThrottled(false)) {
            loadHandler.loadMoreBackground(messageAdapter.getLastMessage());
          }
        }
      }
      refreshTeamMessageReceipt();
      if (!onListViewEventListeners.isEmpty()) {
        for (OnListViewEventListener listener : onListViewEventListeners) {
          listener.onListViewScrollEnd();
        }
      }
    } else {
      if (!onListViewEventListeners.isEmpty()) {
        for (OnListViewEventListener listener : onListViewEventListeners) {
          listener.onListViewScrolling();
        }
      }
    }
  }

  /**
   * 加载去重：同一锚点 {@link #LOAD_MORE_MIN_INTERVAL_MS} 内重复触发只保留一次。
   *
   * @param forward true=向上加载更早消息，false=向下加载更新消息
   * @return true 表示应忽略本次触发
   */
  private boolean isLoadMoreThrottled(boolean forward) {
    ChatMessageBean anchor =
        messageAdapter == null
            ? null
            : (forward ? messageAdapter.getFirstMessage() : messageAdapter.getLastMessage());
    String anchorId = anchor == null ? null : anchor.getMsgClientId();
    long now = android.os.SystemClock.elapsedRealtime();
    String lastAnchorId = forward ? lastLoadMoreForwardAnchorId : lastLoadMoreBackgroundAnchorId;
    long lastAt = forward ? lastLoadMoreForwardAt : lastLoadMoreBackgroundAt;
    if (anchorId != null
        && anchorId.equals(lastAnchorId)
        && now - lastAt < LOAD_MORE_MIN_INTERVAL_MS) {
      return true;
    }
    if (forward) {
      lastLoadMoreForwardAnchorId = anchorId;
      lastLoadMoreForwardAt = now;
    } else {
      lastLoadMoreBackgroundAnchorId = anchorId;
      lastLoadMoreBackgroundAt = now;
    }
    return false;
  }

  @Override
  public void setHasMoreNewerMessages(boolean hasMoreNewerMessages) {
    this.hasMoreNewerMessages = hasMoreNewerMessages;
  }

  @Override
  public void setHasMoreForwardMessages(boolean hasMoreForwardMessages) {
    this.hasMoreForwardMessages = hasMoreForwardMessages;
  }

  @Override
  public void setMultiSelect(boolean multiSelect) {
    if (messageAdapter != null) {
      messageAdapter.setMultiSelect(multiSelect);
    }
  }

  @Override
  public void updateMultiSelectMessage(List<ChatMessageBean> messages) {
    if (messageAdapter != null) {
      messageAdapter.reloadMessages(messages, PAYLOAD_SELECT_STATUS);
    }
  }

  @Override
  public void setMessageMode(int mode) {
    if (messageAdapter != null) {
      messageAdapter.setMessageMode(mode);
    }
  }

  @Override
  public boolean hasMoreNewerMessages() {
    return hasMoreNewerMessages;
  }

  @Override
  public boolean hasMoreForwardMessages() {
    return hasMoreForwardMessages;
  }

  public void refreshTeamMessageReceipt() {
    if (layoutManager != null && loadHandler != null) {
      int firstVisible = layoutManager.findFirstVisibleItemPosition();
      int lastVisible = layoutManager.findLastVisibleItemPosition();
      if (messageAdapter.getMessageList() == null || messageAdapter.getMessageList().isEmpty()) {
        return;
      }
      if (firstVisible < 0
          || lastVisible + 1 > messageAdapter.getMessageList().size()
          || firstVisible > lastVisible + 1) {
        return;
      }
      loadHandler.onVisibleItemChange(
          messageAdapter.getMessageList().subList(firstVisible, lastVisible + 1));
    }
  }

  public int findLastVisibleItemPosition() {
    return layoutManager.findLastVisibleItemPosition();
  }

  public int findLastCompletelyVisibleItemPosition() {
    return layoutManager.findLastCompletelyVisibleItemPosition();
  }

  /**
   * 滚动到消息
   *
   * @param msgUuid 消息uuid
   * @return 是否滚动成功
   */
  public boolean scrollToMessage(String msgUuid) {
    if (messageAdapter != null) {
      int index = searchMessagePosition(msgUuid);
      if (index >= 0) {
        smoothScrollToPosition(index);
        return true;
      }
    }
    return false;
  }

  private boolean needScrollToBottom() {
    if (layoutManager == null) {
      return false;
    }
    int firstPosition = layoutManager.findFirstVisibleItemPosition();
    int count = layoutManager.getChildCount();
    return firstPosition + count >= layoutManager.getItemCount() - 1 && !hasMoreNewerMessages;
  }

  public boolean isLastItemVisibleCompleted() {
    if (layoutManager == null) {
      return false;
    }
    int lastPosition = layoutManager.findLastCompletelyVisibleItemPosition();
    int childCount = messageAdapter.getItemCount();
    return lastPosition >= childCount - 1;
  }

  public boolean isLastItemVisible() {
    if (layoutManager == null) {
      return false;
    }
    int lastPosition = layoutManager.findLastVisibleItemPosition();
    int childCount = messageAdapter.getItemCount();
    return lastPosition >= childCount - 1;
  }

  public ChatMessageBean getLastCompletelyVisibleMessage() {
    if (messageAdapter != null && messageAdapter.getItemCount() > 0) {
      int lastPosition = layoutManager.findLastCompletelyVisibleItemPosition();
      return lastPosition >= 0 ? messageAdapter.getMessageList().get(lastPosition) : null;
    }
    return null;
  }

  public ArrayList<ChatMessageBean> filterMessagesByType(int typeValue) {
    ArrayList<ChatMessageBean> mediaMsgList = new ArrayList<>();
    for (ChatMessageBean msg : messageAdapter.getMessageList()) {
      if (msg.getViewType() == typeValue) {
        mediaMsgList.add(msg);
      }
    }
    return mediaMsgList;
  }

  public interface OnListViewEventListener {
    void onListViewStartScroll();

    void onListViewTouched();

    void onListViewScrolling();

    void onListViewScrollEnd();
  }
}
