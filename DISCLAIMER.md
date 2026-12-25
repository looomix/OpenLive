# OpenLive 免责声明 / Disclaimer

> 最后更新：2026-12-25

## 中文

**一、项目性质**

OpenLive（以下简称"本项目"）是一个开源的电视直播播放器**技术实现**，仅提供播放、频道管理、节目单展示等通用播放器能力。本项目：

1. **不打包、不托管、不分发**任何频道、直播流、播放地址、节目单（EPG）或台标内容；安装包内不含频道数据，仅首次启动时默认尝试导入两个第三方公开订阅地址（见下）；
2. 不运营任何服务器、CDN 或源站，不提供任何形式的直播源订阅服务；
3. 不提供任何破解、绕过授权、规避数字版权保护（DRM）或技术保护措施的功能；
4. **不提供**影视点播聚合、盗版内容索引或任何形式的侵权内容链接。

**默认订阅地址说明**：为便于首次使用，应用在首次启动时会默认尝试导入两个由第三方运营的公开订阅地址——直播源 `https://gh-proxy.com/raw.githubusercontent.com/vbskycn/iptv/refs/heads/master/tv/iptv4.m3u`（经 gh-proxy 镜像的 vbskycn/iptv）与节目单 `http://epg.51zmt.top:8000/e.xml.gz`（epg.51zmt.top）。两者仅作为可删除的默认配置，本项目不运营、不控制、不托管该等服务与内容，也不对其合法性、准确性、可用性作任何推荐或保证。用户可在「直播源」管理中随时删除或替换；继续使用该等默认地址，即表示用户自行评估并承担相应责任。除上述默认地址外，所有其他直播源、EPG、台标均由用户自行通过 URL、本地文件或自建服务导入。

**二、用户责任**

1. 用户通过本项目导入、访问或播放的任何直播源、EPG、台标及其他内容，均由用户**自行选择并自行承担全部责任**。
2. 用户应确保其导入的内容来源合法，已取得相应权利人的授权，或属于法律允许的合理使用范围，并遵守其所在地及内容来源地的全部适用法律法规，包括但不限于：
   - 《中华人民共和国著作权法》《中华人民共和国网络安全法》《中华人民共和国数据安全法》；
   - 《广播电视管理条例》《互联网视听节目服务管理规定》等广播电视与网络视听相关法规；
   - 其他司法辖区关于著作权、广播、电信与网络内容的适用法律。
3. 运营商 IPTV 网络中的组播（`rtp://`、`udp://`）或单播地址，**仅限用户本人合法开通的宽带账号在授权范围内使用**，不得用于转播、分享、售卖或任何形式的再分发；如需在局域网内转换，应遵守与运营商的协议约定。
4. 用户不得利用本项目从事任何违法违规活动，不得传播侵权、违法或有害内容。
5. 因用户导入的来源、使用方式或分发行为引发的任何争议、投诉、行政处罚或法律责任，均由用户自行承担，与本项目作者及贡献者无关。

**三、无担保与责任限制**

本项目按"现状"（AS IS）提供，不附带任何明示或默示的担保，包括但不限于适销性、特定用途适用性、不侵权及无错误。在任何情况下，本项目作者及贡献者均不对因使用或无法使用本项目而产生的任何直接、间接、附带、特殊、惩戒性或后果性损害承担责任。

**四、第三方内容与关联性**

1. 本项目与"电视家"及任何第三方应用、服务、品牌均无关联、合作或背书关系。
2. 本项目所引用的第三方开源项目、文档、台标库、EPG 工具等，其知识产权归各自权利人所有，相关许可与版权声明以原项目为准。
3. 本项目仅提供技术能力，不对用户通过本项目获取的任何第三方内容的合法性、准确性、完整性作任何保证；默认订阅地址（vbskycn/iptv、epg.51zmt.top）由第三方独立运营，与本项目无关联、合作或背书关系。
4. 如权利人认为默认地址或本项目本身侵犯其合法权益，可通过本仓库 Issues 提出，我们将在核实后及时移除相关默认配置。

**五、权利保护与处理机制**

如权利人认为本项目本身或其链接的文档、示例内容侵犯其合法权益，可通过本仓库的 Issues 提交权利证明与具体说明。我们将在核实后及时采取删除、修改或屏蔽等必要措施。

**六、其他**

本免责声明不构成法律意见。在部分司法辖区，本免责声明的全部或部分内容可能不被认可，此时不影响其余条款的效力。本项目作者保留随时修订本声明的权利，修订后的版本自发布之日起生效。

---

## English

**1. Nature of the Project**

OpenLive (the "Project") is an open-source **technical implementation** of a live TV player. It provides generic player capabilities such as playback, channel management, and program guide display only. The Project:

1. does **not** package, host, or distribute any channels, live streams, stream URLs, EPG data, or logos; the installation package contains no channel data, and only attempts on first launch to import two third-party public subscription URLs by default (see below);
2. does not operate any server, CDN, or origin, and does not provide any live-source subscription service;
3. provides no feature to crack, bypass licensing, or circumvent Digital Rights Management (DRM) or other technological protection measures;
4. does **not** provide on-demand video aggregation, piracy indexes, or links to infringing content.

**Default subscription URLs**: For first-run convenience, the app attempts on first launch to import two publicly available subscription URLs operated by third parties — the playlist `https://gh-proxy.com/raw.githubusercontent.com/vbskycn/iptv/refs/heads/master/tv/iptv4.m3u` (vbskycn/iptv via the gh-proxy mirror) and the EPG guide `http://epg.51zmt.top:8000/e.xml.gz` (epg.51zmt.top). They are removable default configurations only; the Project does not operate, control, or host these services or their content, and makes no recommendation or warranty as to their legality, accuracy, or availability. Users may delete or replace them at any time in Sources; continuing to use these default URLs means the user accepts sole responsibility for doing so. Apart from these defaults, all live sources, EPG data, and logos are imported by users themselves from URLs, local files, or self-hosted services.

**2. User Responsibilities**

1. Any live source, EPG data, logo, or other content that a user imports, accesses, or plays through the Project is **selected by the user at the user's sole risk and responsibility**.
2. Users must ensure that the content they import comes from lawful sources, is authorized by the relevant rights holders, or falls within a legally permitted exception, and must comply with all applicable laws and regulations in their jurisdiction and in the jurisdiction of the content source, including but not limited to copyright, broadcasting, telecommunications, and online content laws.
3. Multicast (`rtp://`, `udp://`) or unicast addresses within telecom IPTV networks may **only** be used within the scope of the user's own lawfully subscribed broadband service, and must not be rebroadcast, shared, sold, or redistributed in any form. Any local-network conversion must comply with the agreement with the user's network operator.
4. Users must not use the Project for any unlawful activity or to disseminate infringing, illegal, or harmful content.
5. Any dispute, complaint, administrative penalty, or legal liability arising from a user's imported sources, use, or distribution is the user's sole responsibility and is unrelated to the Project's authors and contributors.

**3. No Warranty and Limitation of Liability**

The Project is provided "AS IS", without warranty of any kind, express or implied, including but not limited to merchantability, fitness for a particular purpose, non-infringement, and freedom from errors. In no event shall the authors or contributors be liable for any direct, indirect, incidental, special, punitive, or consequential damages arising from the use of or inability to use the Project.

**4. Third-Party Content and Affiliation**

1. The Project is not affiliated with, partnered with, or endorsed by "电视家" or any third-party application, service, or brand.
2. Third-party open-source projects, documentation, logo libraries, and EPG tools referenced by the Project remain the property of their respective rights holders, and their licenses and copyright notices prevail.
3. The Project makes no representation or warranty regarding the legality, accuracy, or completeness of any third-party content accessed by users through the Project. The default subscription URLs (vbskycn/iptv, epg.51zmt.top) are operated independently by third parties and are not affiliated with, partnered with, or endorsed by the Project.
4. Rights holders who believe that a default URL or the Project itself infringes their rights may file a takedown request via repository Issues, and verified default configurations will be removed promptly.

**5. Rights Protection and Takedown**

If a rights holder believes that the Project itself or any documentation or sample content it links to infringes their lawful rights, they may file a request with supporting proof via the repository's Issues. Upon verification, we will promptly delete, modify, or block the relevant content as necessary.

**6. Miscellaneous**

This disclaimer does not constitute legal advice. If any part of this disclaimer is held unenforceable in a particular jurisdiction, the remaining provisions shall remain in full force and effect. The authors reserve the right to revise this disclaimer at any time, and revisions take effect upon publication.