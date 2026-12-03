// Copyright (c) 2022 NetEase, Inc. All rights reserved.
// Use of this source code is governed by a MIT license that can be
// found in the LICENSE file.

package com.netease.yunxin.kit.chatkit.ui.page;

import android.os.Bundle;
import android.view.LayoutInflater;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.netease.yunxin.kit.chatkit.ui.R;
import com.netease.yunxin.kit.chatkit.ui.databinding.ChatActivityLayoutBinding;
import com.netease.yunxin.kit.chatkit.ui.model.CloseChatPageEvent;
import com.netease.yunxin.kit.common.ui.activities.BaseLocalActivity;
import com.netease.yunxin.kit.corekit.event.EventCenter;
import com.netease.yunxin.kit.corekit.event.EventNotify;

/** BaseActivity for Chat include P2P chat page and Team chat page */
public abstract class ChatBaseActivity extends BaseLocalActivity {

  ChatActivityLayoutBinding binding;

  protected final EventNotify<CloseChatPageEvent> closeEventNotify =
      new EventNotify<CloseChatPageEvent>() {
        @Override
        public void onNotify(@NonNull CloseChatPageEvent message) {
          finish();
        }

        @NonNull
        @Override
        public String getEventType() {
          return CloseChatPageEvent.EVENT_TYPE;
        }
      };

  @Override
  protected void onCreate(@Nullable Bundle savedInstanceState) {
    super.onCreate(null);
    EventCenter.notifyEventSync(new CloseChatPageEvent());
    EventCenter.registerEventNotify(closeEventNotify);
    binding = ChatActivityLayoutBinding.inflate(LayoutInflater.from(this));
    setContentView(binding.getRoot());
    // 底部导航栏与聊天下方输入栏背景同色（子类按皮肤覆盖颜色）
    changeNavigationBarColor(getBottomBarColorRes());
    initChat();
  }

  protected abstract void initChat();

  /** 聊天下方输入栏的背景色，底部导航栏与其保持一致；fun 皮肤子类覆盖 */
  protected int getBottomBarColorRes() {
    return R.color.color_eef1f4;
  }

  @Override
  protected void onStop() {
    super.onStop();
    //stop message audio
  }

  @Override
  protected void onDestroy() {
    super.onDestroy();
    EventCenter.unregisterEventNotify(closeEventNotify);
  }
}
