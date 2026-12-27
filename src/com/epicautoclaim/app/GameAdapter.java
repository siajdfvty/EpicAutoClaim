package com.epicautoclaim.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 限免列表适配器：封面、标题、类型/原价/截止时间、领取状态、领取/不领取开关。 */
public class GameAdapter extends BaseAdapter {

    /** 「领取 / 不领取」开关点击回调。 */
    public interface OnToggleListener {
        void onToggle(FreeGame g);
    }

    private final LayoutInflater inflater;
    private final List<FreeGame> items;
    private JSONObject results;
    private Set<String> optouts = new HashSet<>();
    private OnToggleListener toggleListener;

    public GameAdapter(Context ctx, List<FreeGame> items) {
        this.inflater = LayoutInflater.from(ctx);
        this.items = items;
        this.results = GameStore.getResults(ctx);
        this.optouts = GameStore.getOptOuts(ctx);
    }

    public void setState(JSONObject r, Set<String> opt) {
        this.results = r == null ? new JSONObject() : r;
        this.optouts = opt == null ? new HashSet<String>() : opt;
        notifyDataSetChanged();
    }

    public void setOnToggleListener(OnToggleListener l) {
        this.toggleListener = l;
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public Object getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    static class Holder {
        ImageView ivCover;
        TextView tvTitle, tvMeta, tvDesc, tvStatus, tvToggle;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        Holder h;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_game, parent, false);
            h = new Holder();
            h.ivCover = convertView.findViewById(R.id.ivCover);
            h.tvTitle = convertView.findViewById(R.id.tvTitle);
            h.tvMeta = convertView.findViewById(R.id.tvMeta);
            h.tvDesc = convertView.findViewById(R.id.tvDesc);
            h.tvStatus = convertView.findViewById(R.id.tvStatus);
            h.tvToggle = convertView.findViewById(R.id.tvToggle);
            convertView.setTag(h);
        } else {
            h = (Holder) convertView.getTag();
        }
        final FreeGame g = items.get(position);
        boolean optOut = optouts.contains(g.id);

        h.tvTitle.setText(g.title);
        h.tvTitle.setTextColor(optOut ? 0xFF7C8AA0 : 0xFFF2F5F8);

        StringBuilder meta = new StringBuilder();
        meta.append("【").append(g.kindLabel()).append("】");
        if (g.originalPriceText != null && !g.originalPriceText.isEmpty()) {
            meta.append(" 原价 ").append(g.originalPriceText);
        }
        if (g.endMs > 0) {
            meta.append(" · 截止 ").append(new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(new Date(g.endMs)));
        } else {
            meta.append(" · 限时免费");
        }
        // 加码好礼里 countriesBlacklist 含 CN 的条目：只是提示，能否领取以领取时页面返回为准
        if (g.regionHint) meta.append(" · 国区账号可能不可领");
        h.tvMeta.setText(meta.toString());

        String desc = g.description == null ? "" : g.description.trim();
        if (desc.isEmpty()) desc = defaultDesc(g);
        h.tvDesc.setText(desc);

        if (optOut) {
            h.tvStatus.setText("不领取");
            h.tvStatus.setTextColor(0xFF94A3B8);
            h.tvStatus.setBackground(pill(0xFF94A3B8, false));
        } else {
            String status = "";
            if (results != null) {
                JSONObject r = results.optJSONObject(g.id);
                if (r != null) status = r.optString("status", "");
            }
            int color = GameStore.color(status);
            h.tvStatus.setText(GameStore.label(status));
            h.tvStatus.setTextColor(color);
            h.tvStatus.setBackground(pill(color, false));
        }

        if (optOut) {
            h.tvToggle.setText("✕ 不领取");
            h.tvToggle.setTextColor(0xFF94A3B8);
            h.tvToggle.setBackground(pill(0xFF64748B, true));
        } else {
            h.tvToggle.setText("✓ 领取");
            h.tvToggle.setTextColor(0xFFBFDBFE);
            h.tvToggle.setBackground(pill(0xFF3B82F6, true));
        }
        h.tvToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (toggleListener != null) toggleListener.onToggle(g);
            }
        });

        ImageLoader.load(h.ivCover, g.coverUrl);
        return convertView;
    }

    private static String defaultDesc(FreeGame g) {
        if ("mobile".equals(g.kind)) return "Epic 手游限时免费，领取后永久入库";
        if ("dlc".equals(g.kind)) return "DLC / 附加内容限时 0 元，需对应本体（没有本体会提示「需要本体」）";
        if ("bundle".equals(g.kind)) return "限时礼包 0 元，领取后永久入库";
        if ("sale".equals(g.kind)) return "发行商限时 -100%，0 元入库";
        if ("extra".equals(g.kind)) return "Epic 加码好礼：特卖期间限时免费的外观礼包/游戏内礼包";
        return "Epic 商城限时免费，领取后永久入库";
    }

    private static GradientDrawable pill(int color, boolean filled) {
        int r = Color.red(color), g = Color.green(color), b = Color.blue(color);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(60f);
        if (filled) {
            d.setColor(Color.argb(0x33, r, g, b));
            d.setStroke(3, Color.argb(0xAA, r, g, b));
        } else {
            d.setColor(Color.argb(0x26, r, g, b));
            d.setStroke(2, Color.argb(0x66, r, g, b));
        }
        return d;
    }
}