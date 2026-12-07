package com.senzhi.identify.service;

import com.senzhi.common.util.JsonUtil;
import com.senzhi.identify.mapper.IdentifyTaskMapper;
import lombok.Data;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 模拟识别接口客户端。
 * 课程设计不接入真实模型：按附件编号的确定性哈希返回预设候选，
 * 调用模式固定为 SIMULATED，每条结果都带“模拟结果”来源说明，不得当作真实推理结论。
 * 任务创建方只依赖本类的输入 / 输出与统一异常。
 */
@Component
public class SimulateClient {

    public static final String MODE = "SIMULATED";
    public static final String FAIL_MESSAGE = "模拟接口超时：示例异常，可重新提交";
    public static final Set<String> TASK_TYPES = Set.of("ANIMAL", "PLANT", "INDIVIDUAL", "COUNT", "AUDIO");

    /** 声音辨识优先返回雀形目（鸣禽）候选 */
    private static final String BIRD_ORDER = "雀形目";

    /** 图像 / 音频候选的示例置信度：第一名明显高于其余，仅用于演示 */
    private static final double[] SCORES_3 = {0.95, 0.62, 0.41};
    private static final double[] SCORES_2 = {0.88, 0.57};

    private final IdentifyTaskMapper taskMapper;

    public SimulateClient(IdentifyTaskMapper taskMapper) {
        this.taskMapper = taskMapper;
    }

    /** 识别请求 */
    @Data
    public static class Request {
        private String taskType;
        private Long attachmentId;
        private boolean simulateFail;
    }

    /** 一条识别结果 */
    @Data
    public static class Candidate {
        private Long speciesId;
        private String individualNo;
        private Integer targetCount;
        private String boxes;
        private BigDecimal score;
        private String label;
        private String resultSource;
    }

    /** 识别响应 */
    @Data
    public static class Response {
        private String mode;
        private List<Candidate> candidates;
    }

    /** 模拟接口调用失败 */
    public static class SimulateException extends RuntimeException {
        public SimulateException(String message) {
            super(message);
        }
    }

    /**
     * 同步调用模拟接口。simulateFail=true 时模拟超时，供页面演示失败反馈与重新提交。
     */
    public Response identify(Request request) {
        if (request == null || request.getTaskType() == null || !TASK_TYPES.contains(request.getTaskType())) {
            throw new SimulateException("不支持的识别任务类型");
        }
        if (request.getAttachmentId() == null) {
            throw new SimulateException("缺少待识别的附件");
        }
        try {
            if (request.isSimulateFail()) {
                throw new SimulateException(FAIL_MESSAGE);
            }
            List<Candidate> candidates = switch (request.getTaskType()) {
                case "ANIMAL", "PLANT" -> speciesCandidates(request.getTaskType(), request.getAttachmentId(), false);
                case "AUDIO" -> speciesCandidates("ANIMAL", request.getAttachmentId(), true);
                case "INDIVIDUAL" -> List.of(individual(request.getAttachmentId()));
                default -> List.of(count(request.getAttachmentId()));
            };
            Response response = new Response();
            response.setMode(MODE);
            response.setCandidates(candidates);
            return response;
        } catch (SimulateException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new SimulateException("模拟接口调用失败：" + ex.getMessage());
        }
    }

    /** 图像 / 音频候选：按附件编号的确定性哈希从已发布物种中取样，同一附件结果可复现 */
    private List<Candidate> speciesCandidates(String category, Long attachmentId, boolean audio) {
        List<Map<String, Object>> pool = List.of();
        if (audio) {
            // 声音辨识优先取雀形目物种；该目没有已发布物种时退回全部动物
            List<Long> orderIds = taskMapper.orderIdsByName(BIRD_ORDER);
            if (!orderIds.isEmpty()) {
                pool = taskMapper.candidateSpecies(category, orderIds);
            }
        }
        if (pool.isEmpty()) {
            pool = taskMapper.candidateSpecies(category, null);
        }
        if (pool.isEmpty()) {
            throw new SimulateException("模拟接口没有可用的已发布物种候选");
        }
        String source = audio
                ? "模拟结果：按音频样本编号返回预设候选"
                : "模拟结果：按附件编号返回图鉴预设候选（非真实推理）";
        double[] bases = audio ? SCORES_2 : SCORES_3;
        long seed = seed(attachmentId);
        List<Candidate> out = new ArrayList<>();
        for (int index : pick(seed, pool.size(), Math.min(bases.length, pool.size()))) {
            Map<String, Object> species = pool.get(index);
            Candidate c = new Candidate();
            c.setSpeciesId(((Number) species.get("id")).longValue());
            c.setLabel(String.valueOf(species.get("name")));
            c.setScore(score(seed, out.size(), bases[out.size()]));
            c.setResultSource(source);
            out.add(c);
        }
        return out;
    }

    /** 个体比对：返回样本库个体编号与相似度，不关联物种 */
    private Candidate individual(Long attachmentId) {
        long seed = seed(attachmentId);
        Candidate c = new Candidate();
        c.setIndividualNo(String.format("IND-%04d", 1 + floorMod(seed, 9999)));
        c.setScore(score(seed, 0, 0.83));
        c.setLabel("个体比对命中");
        c.setResultSource("模拟结果：个体编号由附件编号确定，未比对接入的样本库");
        return c;
    }

    /** 无人机目标计数：返回目标数量与 2~4 个 0~1 比例坐标的矩形框 */
    private Candidate count(Long attachmentId) {
        long seed = seed(attachmentId);
        int boxCount = 2 + (int) floorMod(seed >>> 5, 3);
        List<Map<String, Object>> boxes = new ArrayList<>();
        for (int i = 0; i < boxCount; i++) {
            long b = seed >>> (7 * (i + 1));
            double w = 0.12 + floorMod(b, 23) * 0.01;
            double h = 0.12 + floorMod(b >>> 9, 23) * 0.01;
            Map<String, Object> box = new LinkedHashMap<>();
            box.put("x", round3(floorMod(b >>> 3, (long) Math.round((1 - w) * 100) + 1) * 0.01));
            box.put("y", round3(floorMod(b >>> 13, (long) Math.round((1 - h) * 100) + 1) * 0.01));
            box.put("w", round3(w));
            box.put("h", round3(h));
            boxes.add(box);
        }
        Candidate c = new Candidate();
        c.setTargetCount(1 + (int) floorMod(seed, 30));
        c.setBoxes(JsonUtil.toJson(boxes));
        c.setScore(score(seed, 0, 0.97));
        c.setLabel("目标计数");
        c.setResultSource("模拟结果：目标数量与矩形框为预设示例，非真实检测");
        return c;
    }

    /** 附件编号的确定性哈希；乘以黄金分割常数使相邻编号的结果互不相同 */
    static long seed(Long attachmentId) {
        long seed = attachmentId * 0x9E3779B97F4A7C15L;
        return seed ^ (seed >>> 32);
    }

    /** 从 n 个候选中取 k 个不同的下标：起点与步长都由哈希决定 */
    private static List<Integer> pick(long seed, int n, int k) {
        List<Integer> picked = new ArrayList<>();
        Set<Integer> used = new HashSet<>();
        int cursor = (int) floorMod(seed, n);
        int stride = 1 + (int) floorMod(seed >>> 8, Math.max(1, n - 1));
        for (int i = 0; picked.size() < k; i++) {
            if (used.add(cursor)) {
                picked.add(cursor);
            }
            // 步长与候选数不互质时只会在同一组下标内循环，走满一圈后改为逐个顺延
            cursor = (int) floorMod(cursor + (i >= n ? 1 : stride), n);
        }
        return picked;
    }

    /** 基准置信度加 ±0.008 的确定性扰动，保留 4 位小数 */
    private static BigDecimal score(long seed, int rank, double base) {
        double delta = (floorMod(seed >>> (rank * 5), 5) - 2) * 0.004;
        return BigDecimal.valueOf(Math.max(0.01, Math.min(0.9999, base + delta)))
                .setScale(4, RoundingMode.HALF_UP);
    }

    private static double round3(double value) {
        return Math.round(value * 1000) / 1000.0;
    }

    private static long floorMod(long a, long b) {
        return Long.remainderUnsigned(a, b);
    }
}
