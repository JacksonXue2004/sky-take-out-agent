# Deploying the demo

The demo can go online in two ways, and both can be free for a student:

| | Render, Vercel and TiDB Cloud | One VM |
| --- | --- | --- |
| Cost | Free plans, no credit card | Azure for Students covers it for 12 months; about $12.84 a month on AWS |
| Address | `https://<project>.vercel.app`, with HTTPS | `http://<public IP>/`, without HTTPS |
| When nobody uses it | The services stop after 15 minutes, and the next visitor waits for them to start | Always running |
| Database | The original deployment's TiDB Cloud Starter cluster | MySQL 8 on the VM |
| Assistant | Yes, with a Gemini API key | No |
| Setup | The original deployment first, then a few clicks | One script in the cloud's browser shell |

GitHub Actions builds the images and publishes them to GitHub Container Registry, so neither way builds the backend itself.

## Render, Vercel and TiDB Cloud

[render.yaml](../render.yaml) adds this version, with the AI ordering assistant, next to a deployment of the original repository, [sky-take-out](https://github.com/JacksonXue2004/sky-take-out), in the same Render workspace. Deploy that one first, as its `docs/DEPLOY.md` describes. Its TiDB database and its Key Value instance serve both sites, so they share the menu, the customer accounts and the orders.

| Part | Runs on | Free plan |
| --- | --- | --- |
| Customer app | Vercel project | Hobby, for personal and non-commercial projects |
| Backend | Render web service `sky-take-out-agent-api`, from the `sky-agent-backend` image | 512 MB of memory, 0.1 CPU; the workspace's 750 instance hours a month are shared by all its free services |
| Agent service | Render web service `sky-take-out-agent-ai`, from the `sky-agent-service` image | The same |
| Model | Gemini API, with a key from Google AI Studio | Requests per minute and per day, shown in AI Studio |
| Database and Redis | The original deployment's TiDB cluster and Key Value instance | |

Vercel forwards the customer app's `/user/*` and `/notify/*` requests to the backend, as the rewrites in [sky-frontend-user/vercel.json](../sky-frontend-user/vercel.json) say. Free web services on Render cannot receive private network requests, so the backend calls the agent at `https://sky-take-out-agent-ai.onrender.com`, and the agent's tools call the backend's public address. The agent refuses requests to `/chat` without the internal token that Render generates for both services.

### 1. Images

1. The `Publish Docker images` workflow publishes `sky-agent-backend` and `sky-agent-service` when changes reach `main`.
2. On GitHub, open each of the two packages, then Package settings, Change visibility, Public, so that Render pulls them without credentials.

### 2. Backend and agent

1. On [render.com](https://render.com), in the workspace of the original deployment, choose **New**, then **Blueprint**, and enter this repository's URL.
2. Render reads render.yaml and asks for `LLM_API_KEY`, the Gemini API key. It copies the database settings from `sky-take-out-api` and the cache address from `sky-take-out-cache`, and it generates the JWT secrets and the internal token.
3. Once both services are live, `https://sky-take-out-agent-api.onrender.com/user/shop/status` answers `{"code":1,"msg":null,"data":1}`, and `https://sky-take-out-agent-ai.onrender.com/healthz` answers `{"status":"ok","llm_configured":true}`.

If Render gives a service another address, because someone else already has that name, put the new address in render.yaml (`ASSISTANT_URL` or `BACKEND_URL`) and in both `vercel.json` files, push, and sync the Blueprint.

### 3. Customer app

1. On [vercel.com](https://vercel.com), choose **Add New**, then **Project**, and import this repository with **Root Directory** set to `sky-frontend-user`. Vercel detects Vite; deploy.
2. The merchant portal deploys the same way from `sky-frontend-admin`. It is optional: the original deployment's merchant portal shows the same orders, but the order alerts of this site come only from this backend.

### What to expect

- **The services sleep.** Each one stops after 15 minutes without requests and starts again on the next one. The backend needs about 2 minutes to start, and until it is up the customer app shows an error, because it gives up on a request after 10 seconds. For the chat, the backend waits up to 85 seconds for the agent and the model, and the customer app 90 seconds.
- **The assistant can be unavailable** past its daily limits (10 messages per customer and 120 in total, in render.yaml) and when Gemini refuses a request. The chat then says so, and ordering from the menu keeps working.
- **Personal data.** Google may use the messages of free-tier requests to improve its products, so the chat asks customers not to share personal details.

### Updating

- **Customer app.** Vercel deploys again on every push to `main`.
- **Backend and agent.** Render does not redeploy an image-backed service by itself. After the `Publish Docker images` workflow finishes, open each service and choose **Manual Deploy**, then **Deploy latest reference**.

### Clean up

Delete the two Render services and the Vercel project. The database and the cache belong to the original deployment.

## One VM

The whole application runs on one small Linux VM with Docker Compose: MySQL, Redis, the backend and both Nginx frontends, started from `compose.production.yml` plus the 1 GiB settings in [deploy/compose.small-host.yml](../deploy/compose.small-host.yml). The VM only pulls the images: building them on a small burstable VM would be slow and would use up its CPU credits. It runs the images of the original repository, so it has no assistant.

Nothing else is created: no managed database, cache, load balancer, NAT gateway or domain. Each of those has a monthly price of its own.

| Cloud | Cost | Launcher |
| --- | --- | --- |
| Azure for Students | Covered for 12 months. The VM size and two 64 GiB SSDs are among the 12-month free services, and the public IP, about $3.65 a month, comes out of the $100 credit. No credit card; renewable every year while you are a student. | [deploy/azure/launch.sh](../deploy/azure/launch.sh) |
| AWS | About $12.84 a month in us-east-1. Accounts opened on or after 15 July 2025 get credits that cover it for up to 6 months on the Free plan. | [deploy/aws/launch.sh](../deploy/aws/launch.sh) |

Both launchers boot the VM with [deploy/first-boot.sh](../deploy/first-boot.sh), which works on Ubuntu and Amazon Linux 2023 on x86_64, so any VM of that kind with 1 GiB of memory can run the demo.

### Azure for Students

**Account.** Sign up at [azure.microsoft.com/free/students](https://azure.microsoft.com/en-us/free/students/) with your school email address. No credit card is needed. When the credit runs out, Azure disables the subscription instead of billing it, unless you choose to move to pay-as-you-go.

**Launch.** Sign in to [portal.azure.com](https://portal.azure.com), open Cloud Shell (the terminal icon in the top bar), choose Bash, and run:

```bash
curl -fsSLO https://raw.githubusercontent.com/JacksonXue2004/sky-take-out/main/deploy/azure/launch.sh
bash launch.sh
```

The script reads the regions the subscription may deploy to (Azure for Students allows only a few) and picks the first one that offers `Standard_B2ats_v2` (2 vCPU, 1 GiB), or else `Standard_B1s`. Then it asks before creating anything. On `y` it creates the resource group `sky-take-out` with the VM (Ubuntu 24.04, 64 GiB Premium SSD, static public IP) and opens ports 80 and 8081. It opens no SSH port. To run commands on the VM, use `az vm run-command` from Cloud Shell, as the script prints at the end:

```bash
az vm run-command invoke -g sky-take-out -n sky-take-out --command-id RunShellScript --query "value[0].message" -o tsv --scripts "tail -n 25 /var/log/cloud-init-output.log"
```

A day after launching, check Cost Management in the portal to confirm that only the public IP draws on the credit.

**Clean up.** `az group delete --name sky-take-out` deletes the VM, its disk, its IP address and everything else the launcher created.

### AWS

On-demand prices in us-east-1, November 2026:

| Item | Price | Per month |
| --- | ---: | ---: |
| t3.micro instance (2 vCPU, 1 GiB) | $0.0104 per hour | $7.59 |
| 20 GiB gp3 root volume | $0.08 per GiB-month | $1.60 |
| Public IPv4 address | $0.005 per hour | $3.65 |
| Data transfer out | first 100 GB per month free | $0 |
| **Total** | | **about $12.84** |

New accounts get $100 in credits at sign-up and up to $100 more for trying listed services. On the Free plan the account is never billed, and it closes after 6 months or when the credits run out. Older accounts are past their 12-month free tier and pay the prices above. Set a monthly cost budget of $15 with an email alert; an alert then means something else is running. T3 instances launch with unlimited CPU credits, which an idle demo never touches, so do not load-test the instance.

**Launch from CloudShell.** In the AWS console with **US East (N. Virginia)** selected, open CloudShell (the terminal icon in the top bar) and run:

```bash
curl -fsSLO https://raw.githubusercontent.com/JacksonXue2004/sky-take-out/main/deploy/aws/launch.sh
bash launch.sh
```

It finds the default VPC, a subnet whose zone offers t3.micro, and the latest Amazon Linux 2023 image, then asks before creating anything. On `y` it creates the `sky-take-out` security group (80 and 8081 open; SSH only through EC2 Instance Connect), launches the instance with a 20 GiB gp3 volume, and prints the addresses. It will not start a second instance named `sky-take-out`.

**Or use the launch wizard** with: Amazon Linux 2023 (64-bit x86), `t3.micro`, a security group allowing 80 and 8081 from anywhere and SSH from the prefix list `com.amazonaws.us-east-1.ec2-instance-connect`, 20 GiB gp3, and the entire contents of [deploy/first-boot.sh](../deploy/first-boot.sh) as User data.

**A stable address.** The public IPv4 address changes when the instance is stopped and started. An Elastic IP keeps it; it costs the same while attached to a running instance, but is also billed while the instance is stopped, until released.

**Clean up.** Stopping the instance ends the instance and IPv4 charges; the volume keeps billing. Terminating it ends all charges and deletes the volume.

### First boot

The first boot takes about 5 to 10 minutes. `first-boot.sh` installs Docker and the Compose plugin, adds 2 GiB of swap, clones this repository to `/opt/sky-take-out`, and runs [deploy/setup.sh](../deploy/setup.sh), which:

- writes `.env` with new random database, Redis and JWT secrets, and turns on the simulated checkout
- starts MySQL, which creates the schema and demo menu from `docker/mysql/init`
- replaces the seeded merchant password `123456` with a random one before anything is reachable
- starts the backend and both frontends, and waits until all of them are healthy

The log is `/var/log/cloud-init-output.log`; it ends with `Sky Take-Out is running.` Then open the customer app at `http://<public IP>/` and the merchant portal at `http://<public IP>:8081/`. The merchant user is `admin`, and its password is in `/opt/sky-take-out/admin-password.txt`.

If the first boot stopped partway, fix the cause and run `sudo bash /opt/sky-take-out/deploy/setup.sh` on the VM. It keeps whatever was already done.

### Updating the VM

On the VM:

```bash
cd /opt/sky-take-out
sudo git pull
sudo docker compose pull
sudo docker compose up -d
```

`.env`, the database and the merchant password are kept. A release that adds a schema file under `docker/mysql/init` needs that file applied once, as described in [docker/mysql/init/README.md](../docker/mysql/init/README.md). Useful checks: `sudo docker compose ps`, `sudo docker compose logs -f backend`, `free -m`, and `sudo docker stats --no-stream`.

### Limitations of the VM

- **HTTP only.** There is no domain or TLS certificate, so browsers mark the pages "Not secure".
- **No backups.** Everything lives on one disk. A snapshot is a cheap copy if the data matters.

## Limitations of both setups

- **Simulated payments**, as in the local demo: customers mark their own orders paid, and no money moves.
- **Public merchant portal.** Anyone with the password can change the menu and orders.
- **Image upload needs Aliyun OSS.** The demo menu's photos ship with the frontends, but a merchant who uploads a new dish photo needs Aliyun OSS credentials.
