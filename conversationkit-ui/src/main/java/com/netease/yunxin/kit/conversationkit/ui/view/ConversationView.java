// Copyright (c) 2022 NetEase, Inc. All rights reserved.
// Use of this source code is governed by a MIT license that can be
// found in the LICENSE file.

package com.netease.yunxin.kit.conversationkit.ui.view;

import static com.netease.yunxin.kit.conversationkit.ui.common.ConversationConstant.LIB_TAG;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.netease.yunxin.kit.alog.ALog;
import com.netease.yunxin.kit.common.ui.viewholder.ViewHolderClickListener;
import com.netease.yunxin.kit.conversationkit.ui.IConversationFactory;
import com.netease.yunxin.kit.conversationkit.ui.R;
import com.netease.yunxin.kit.conversationkit.ui.model.ConversationBean;
import com.netease.yunxin.kit.conversationkit.ui.model.ConversationGroupBean;
import com.netease.yunxin.kit.conversationkit.ui.model.ConversationHeaderBean;
import com.netease.yunxin.kit.conversationkit.ui.page.interfaces.ILoadListener;
import java.util.Comparator;
import java.util.List;

/** 会话View，封装会话列表的视图 UI和处理逻辑聚合 */
public class ConversationView extends FrameLayout {

  private final String TAG = "ConversationView";
  private RecyclerView recyclerView;
  private ConversationAdapter adapter;
  private ConversationGroupBar stickyGroupBar;
  private ILoadListener loadMoreListener;
  private final int LOAD_MORE_DIFF = 5;

  private LinearLayoutManager conversationLayoutManager;

  public ConversationView(Context context) {
    super(context);
    init(null);
  }

  public ConversationView(Context context, @Nullable AttributeSet attrs) {
    super(context, attrs);
    init(attrs);
  }

  public ConversationView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
    super(context, attrs, defStyleAttr);
    init(attrs);
  }

  public RecyclerView getRecyclerView() {
    return this.recyclerView;
  }

  private void init(AttributeSet attrs) {
    recyclerView = new RecyclerView(getContext());
    recyclerView.setId(R.id.conversation_rv);
    this.addView(
        recyclerView,
        new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    stickyGroupBar = new ConversationGroupBar(getContext());
    stickyGroupBar.setVisibility(View.GONE);
    this.addView(
        stickyGroupBar,
        new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    conversationLayoutManager = new LinearLayoutManager(getContext());
    adapter = new ConversationAdapter(conversationLayoutManager);
    recyclerView.setLayoutManager(conversationLayoutManager);
    recyclerView.setAdapter(adapter);
    // 监听滚动，当滚动到底部触发加载更多
    recyclerView.addOnScrollListener(
        new RecyclerView.OnScrollListener() {
          @Override
          public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
            super.onScrollStateChanged(recyclerView, newState);
            if (newState == RecyclerView.SCROLL_STATE_IDLE) {
              int position = conversationLayoutManager.findLastVisibleItemPosition();
              int startPosition = conversationLayoutManager.findFirstVisibleItemPosition();
              if (loadMoreListener != null) {
                if (loadMoreListener.hasMore()
                    && adapter.getItemCount() < position + LOAD_MORE_DIFF) {
                  ConversationBean last = adapter.getData(adapter.getItemCount() - 1);
                  loadMoreListener.loadMore(last);
                }
                loadMoreListener.onScrollStateIdle(startPosition, position);
              }
            }
          }

          @Override
          public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
            super.onScrolled(recyclerView, dx, dy);
            updateStickyGroupBarVisibility();
          }
        });
  }

  // 设置加载更多监听
  public void setLoadMoreListener(ILoadListener listener) {
    this.loadMoreListener = listener;
  }

  // 设置点击事件监听，用于处理点击事件
  public void setItemClickListener(ViewHolderClickListener listener) {
    adapter.setViewHolderClickListener(listener);
  }

  // 列表RecyclerView添加分割线
  public void addItemDecoration(RecyclerView.ItemDecoration decoration) {
    recyclerView.addItemDecoration(decoration);
  }

  // 设置ViewHolder工厂，用于创建ViewHolder
  public void setViewHolderFactory(IConversationFactory factory) {
    adapter.setViewHolderFactory(factory);
  }

  // 设置比较器，用于排序
  public void setComparator(Comparator<ConversationBean> comparator) {
    this.adapter.setComparator(comparator);
  }

  // 设置数据，用于初始化数据，清理并添加数据
  public void setData(List<ConversationBean> data) {
    if (adapter != null) {
      adapter.setData(data);
    }
  }

  public void setHeaderData(List<ConversationHeaderBean> data) {
    if (adapter != null) {
      adapter.setHeaderData(data);
      updateStickyGroupBarVisibility();
    }
  }

  public void setConversationGroups(
      List<ConversationGroupBean> groups,
      String selectedGroupId,
      ConversationGroupBar.OnGroupClickListener listener) {
    if (adapter != null) {
      adapter.setConversationGroups(groups, selectedGroupId, listener);
      stickyGroupBar.setOnGroupClickListener(listener);
      stickyGroupBar.setGroupsAndSelected(groups, selectedGroupId);
      updateStickyGroupBarVisibility();
    }
  }

  public void clearConversationGroups() {
    if (adapter != null) {
      adapter.setConversationGroups(null, ConversationGroupBean.ID_ALL, null);
    }
    if (stickyGroupBar != null) {
      stickyGroupBar.setVisibility(View.GONE);
    }
  }

  public void setConversationGroupBarBackgroundColorRes(int colorRes) {
    if (stickyGroupBar != null) {
      stickyGroupBar.setBackgroundColorRes(colorRes);
    }
  }

  public void setConversationGroupBarFunStyle(boolean funStyle) {
    if (adapter != null) {
      adapter.setConversationGroupBarFunStyle(funStyle);
    }
    if (stickyGroupBar != null) {
      stickyGroupBar.setFunStyle(funStyle);
    }
  }

  public void setSelectedConversationGroup(String selectedGroupId) {
    if (adapter != null) {
      adapter.setSelectedGroupId(selectedGroupId);
      stickyGroupBar.setSelectedId(selectedGroupId);
      updateStickyGroupBarVisibility();
    }
  }

  // 添加数据，追加到列表末尾
  public void addData(List<ConversationBean> data) {
    if (adapter != null) {
      adapter.appendData(data);
    }
  }

  public void addForwardData(List<ConversationBean> data) {
    if (adapter != null) {
      adapter.addForwardData(data);
    }
  }

  // 更新数据，用于更新数据，替换原有数据，没有则添加
  public void update(List<ConversationBean> data) {
    if (adapter != null) {
      ALog.d(LIB_TAG, TAG, "update ConversationBean list, start");
      adapter.update(data);
      ALog.d(LIB_TAG, TAG, "update ConversationBean list, end");
    }
  }

  // 更新数据，用于更新数据，替换原有数据，没有则添加
  public void update(ConversationBean data) {
    if (adapter != null) {
      ALog.d(LIB_TAG, TAG, "update ConversationBean, start");
      adapter.update(data);
      ALog.d(LIB_TAG, TAG, "update ConversationBean, end");
    }
  }

  public void updateConversation(List<String> idList) {
    if (adapter != null) {
      adapter.updateItem(idList);
    }
  }

  public void resetBotConversationRouter(String conversationId) {
    if (adapter != null) {
      adapter.resetBotConversationRouter(conversationId);
    }
  }

  /**
   * 获取指定位置的会话ID
   *
   * @param start
   * @param end
   * @return
   */
  public List<String> getContentDataID(int start, int end) {
    if (adapter != null) {
      return adapter.getContentDataID(start, end);
    }
    return null;
  }

  // 移除数据
  public void remove(List<String> data) {
    ALog.d(LIB_TAG, TAG, " remove, start");
    if (adapter != null) {
      adapter.removeData(data);
    }
  }

  public void removeAll() {
    if (adapter != null) {
      adapter.removeAll();
    }
  }

  public int getDataSize() {
    if (adapter != null) {
      return adapter.getItemCount();
    }
    return 0;
  }

  public int getContentDataSize() {
    if (adapter != null) {
      return adapter.getContentCount();
    }
    return 0;
  }

  // 移除会话
  public void removeConversation(String id) {
    if (adapter != null) {
      adapter.removeData(id);
    }
  }

  // 更新@信息
  public void updateAit(List<String> idList) {
    if (adapter != null) {
      adapter.updateAit(idList);
    }
  }

  // 添加置顶UI
  public void addStickTop(String id) {
    if (adapter != null) {
      adapter.addStickTop(id);
    }
  }

  // 移除置顶UI
  public void removeStickTop(String id) {
    if (adapter != null) {
      adapter.removeStickTop(id);
    }
  }

  public void setShowTag(boolean show) {
    if (adapter != null) {
      adapter.setShowTag(show);
    }
  }

  public void refreshConversations() {
    if (adapter != null) {
      adapter.refreshConversations();
    }
  }

  private void updateStickyGroupBarVisibility() {
    if (adapter == null || !adapter.hasGroupBar()) {
      stickyGroupBar.setVisibility(View.GONE);
      return;
    }
    int groupPosition = adapter.getGroupBarPosition();
    if (groupPosition == RecyclerView.NO_POSITION) {
      stickyGroupBar.setVisibility(View.GONE);
      return;
    }
    int firstPosition = conversationLayoutManager.findFirstVisibleItemPosition();
    View groupView = conversationLayoutManager.findViewByPosition(groupPosition);
    boolean shouldStick =
        (groupView != null && groupView.getTop() <= 0)
            || (groupView == null && firstPosition > groupPosition);
    boolean stickyVisible = stickyGroupBar.getVisibility() == View.VISIBLE;
    if (shouldStick) {
      // 首次吸顶：把列表内分组栏的横向滚动位置同步给吸顶层，避免选中 tab 位置突跳
      if (!stickyVisible) {
        stickyGroupBar.setVisibility(View.VISIBLE);
        stickyGroupBar.setScrollOffset(adapter.getGroupBarScrollOffset());
      }
    } else {
      // 取消吸顶：把吸顶层的横向滚动位置同步回列表内分组栏
      if (stickyVisible) {
        adapter.setGroupBarScrollOffset(stickyGroupBar.getScrollOffset());
      }
      stickyGroupBar.setVisibility(View.GONE);
    }
  }

  public List<ConversationBean> getDataList() {
    if (adapter != null) {
      return adapter.getConversationList();
    }
    return null;
  }

  public int getFirstVisiblePosition() {
    if (conversationLayoutManager != null) {
      return conversationLayoutManager.findFirstVisibleItemPosition();
    }
    return 0;
  }

  /** 分组栏当前是否处于吸顶展示（列表已滚过分组栏） */
  public boolean isGroupBarSticky() {
    return stickyGroupBar != null && stickyGroupBar.getVisibility() == View.VISIBLE;
  }

  /** 切换分组后回到列表首页，并保持分组栏切换前的展示方式： 吸顶时首条会话贴顶（分组栏继续吸顶），否则回到整个列表顶部（分组栏回到列表内原位置）。 */
  public void scrollToConversationsStart(boolean keepSticky) {
    if (conversationLayoutManager == null || adapter == null) {
      return;
    }
    int position = 0;
    int offset = 0;
    if (keepSticky) {
      int groupBarPosition = adapter.getGroupBarPosition();
      if (groupBarPosition != RecyclerView.NO_POSITION) {
        position = groupBarPosition + 1;
        // 吸顶层叠加在列表上方，补偿其高度，首条会话才不会被 tab 栏遮住
        offset = stickyGroupBar.getHeight();
      }
    }
    conversationLayoutManager.scrollToPositionWithOffset(position, offset);
  }

  public int getLastVisiblePosition() {
    if (conversationLayoutManager != null) {
      return conversationLayoutManager.findLastVisibleItemPosition();
    }
    return 0;
  }
}
